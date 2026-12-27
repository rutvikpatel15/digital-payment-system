package com.rutvik.payment.local;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rutvik.payment.sdk.*;
import com.rutvik.payment.sdk.PaymentClient.*;
import com.sun.net.httpserver.HttpServer;
import com.zaxxer.hikari.HikariDataSource;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;
import java.util.stream.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.junit.jupiter.api.Assertions.*;
import static java.util.concurrent.TimeUnit.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named="BENCH_RUN", matches="[a-f0-9]{32}")
class PaymentBenchmark {
    static String env(String key) { return Objects.requireNonNull(System.getenv(key), key); }
    static int option(String key) { return Integer.parseInt(env("BENCH_"+key)); }
    static final int TIMEOUT = option("TIMEOUT");
    static final int DATA = option("DATA");
    static final int REQUESTS = option("REQUESTS");
    static final int POLL = option("POLL");
    static final Path OUTPUT = Path.of(env("BENCH_OUTPUT"));
    static final String RECEIVER = "http://127.0.0.1:"+env("PAYMENT_RECEIVER_PORT")+"/events";

    @DynamicPropertySource static void isolate(DynamicPropertyRegistry props) {
        int port = Integer.parseInt(env("PAYMENT_FIXTURE_PORT"));
        assertTrue(port > 1024 && port != 5435);
        assertEquals("fixture_"+env("BENCH_RUN"), env("TEST_DB_USERNAME"));
        assertEquals("test", env("SPRING_PROFILES_ACTIVE"));
        props.add("spring.datasource.url", () -> "jdbc:postgresql://127.0.0.1:"+port+"/digital_payment_test_db");
        props.add("spring.datasource.username", () -> env("TEST_DB_USERNAME"));
        props.add("spring.datasource.password", () -> env("TEST_DB_PASSWORD"));
        props.add("WEBHOOK_DESTINATIONS", () -> RECEIVER);
        props.add("webhooks.initial", () -> 200);
        props.add("jobs.initial", () -> 200);
        props.add("LOCAL_OUTBOX_POLL_MS", () -> POLL);
        props.add("webhooks.poll", () -> 1000);
    }

    @Autowired org.springframework.transaction.ConfigurableTransactionManager transactions;
    final Map<org.springframework.transaction.TransactionExecution,Long> starts = new ConcurrentHashMap<>();
    void listen() {
        transactions.addListener(new org.springframework.transaction.TransactionExecutionListener() {
            public void afterBegin(org.springframework.transaction.TransactionExecution tx, Throwable error) {
                if(error==null) starts.put(tx,System.nanoTime());
            }
            public void afterCommit(org.springframework.transaction.TransactionExecution tx, Throwable error) {
                var start=starts.remove(tx);
                if(start!=null && error==null) sample("dbCommit",ms(start));
            }
            public void afterRollback(org.springframework.transaction.TransactionExecution tx, Throwable error) {
                starts.remove(tx);
            }
        });
    }
    @Autowired JdbcTemplate db;
    @Autowired HikariDataSource pool;
    @Autowired JwtDecoder decoder;
    @Autowired WalletService wallets;
    @Autowired ObjectMapper json;
    @LocalServerPort int port;
    final List<Map<String,Object>> rows = new ArrayList<>();
    final Map<String,Queue<Double>> samples = new ConcurrentHashMap<>();
    final Map<String,AtomicInteger> failures = new ConcurrentHashMap<>();
    final AtomicInteger timeouts = new AtomicInteger();
    final Set<UUID> received = ConcurrentHashMap.newKeySet();
    final AtomicInteger rejected = new AtomicInteger();
    final AtomicInteger attempts = new AtomicInteger();
    final AtomicInteger journeys = new AtomicInteger();
    final AtomicInteger delta = new AtomicInteger();
    final List<PaymentClient> clients = new ArrayList<>();
    record Actor(UUID wallet, Credentials credentials, PaymentClient client, String token) {}
    Actor left, right;
    PaymentClient auth;
    HttpServer server;
    PaymentClient.Builder builder() {
        return PaymentClient.builder().baseUrl("http://127.0.0.1:"+port)
            .requestTimeout(Duration.ofSeconds(TIMEOUT)).maxRetries(0);
    }
    Actor actor() {
        var credentials = new Credentials(UUID.randomUUID()+"@example.test", UUID.randomUUID().toString());
        var token = auth.register(credentials).accessToken();
        var client = builder().accessToken(token).build();
        clients.add(client);
        var jwt = decoder.decode(token);
        var id = (UUID)wallets.create(client.me().id(),jwt).get("id");
        wallets.deposit(id,new BigDecimal("1000.00"),UUID.randomUUID().toString(),jwt);
        return new Actor(id,credentials,client,token);
    }
    long count(String sql) { return db.queryForObject(sql,Long.class); }
    void seed() {
        // Alternate direction so imported historical journals have zero net impact.
        db.update("""
            insert into transaction_schema.transfers(id,idempotency_key,source_wallet,destination_wallet,amount,created_at)
            select gen_random_uuid(),'history-'||i,case when i%2=0 then ? else ? end,
                   case when i%2=0 then ? else ? end,0.01,now()-interval '2 days'-i*interval '1 second'
            from generate_series(1,?) i
            """,left.wallet,right.wallet,right.wallet,left.wallet,DATA);
        db.update("""
            insert into transaction_schema.ledger_entries(id,operation_id,account_id,amount,created_at)
            select gen_random_uuid(),id,source_wallet::text,-amount,created_at from transaction_schema.transfers
            union all select gen_random_uuid(),id,destination_wallet::text,amount,created_at from transaction_schema.transfers
            """);
        db.update("""
            insert into payment_schema.payments(id,idempotency_key,source_wallet,destination_wallet,amount,status,transfer_id,created_at)
            select gen_random_uuid(),idempotency_key,source_wallet,destination_wallet,amount,'COMPLETED',id,created_at
            from transaction_schema.transfers
            """);
        db.execute("ANALYZE");
    }

    void receiver() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",Integer.parseInt(env("PAYMENT_RECEIVER_PORT"))),0);
        var hook = left.client.registerWebhook(new WebhookEndpoint(RECEIVER));
        var verifier = new WebhookVerifier(hook.secret());
        server.createContext("/events", exchange -> {
            try (exchange) {
                var h = exchange.getRequestHeaders();
                var event = verifier.verify(exchange.getRequestBody().readAllBytes(),
                        h.getFirst("Webhook-Timestamp"),h.getFirst("Webhook-Signature"));
                received.add(event.id());
                if (option("DELAY")>0) MILLISECONDS.sleep(option("DELAY"));
                exchange.sendResponseHeaders(attempts.incrementAndGet()<=option("FAILURES") ? 503 : 204,-1);
            } catch (Exception error) { rejected.incrementAndGet(); }
        });
        server.start();
    }

    static double ms(long begin) { return (System.nanoTime()-begin)/1e6; }
    void sample(String op,double value) {
        samples.computeIfAbsent(op,k->new ConcurrentLinkedQueue<>()).add(value);
    }
    <T> T timed(String op, Supplier<T> action) {
        long start = System.nanoTime();
        try {
            T value = action.get();
            sample(op,ms(start));
            return value;
        } catch (RuntimeException failure) {
            failures.computeIfAbsent(op,k->new AtomicInteger()).incrementAndGet();
            for(Throwable t=failure;t!=null;t=t.getCause()) {
                if((t instanceof PaymentException.Transport && t.getMessage().contains("Timeout")) || t instanceof java.net.http.HttpTimeoutException || t instanceof TimeoutException) {
                    timeouts.incrementAndGet();
                    break;
                }
            }
            throw failure;
        }
    }
    void journey(int i) throws Exception {
        boolean forward = i%2==0 || env("BENCH_MODE").equals("Shared");
        var a = forward ? left : right;
        var b = forward ? right : left;
        var api = a.client;
        String key = UUID.randomUUID().toString();
        timed("login",()->auth.login(a.credentials));
        timed("balance",()->api.wallet(a.wallet));
        var movement = new Movement(a.wallet,b.wallet,new BigDecimal("0.01"));
        timed("transfer",()->api.transfer(movement,key+"-t"));
        delta.addAndGet(forward ? -1 : 1);
        var pay = new Movement(a.wallet,b.wallet,new BigDecimal("0.10"));
        long start = System.nanoTime();
        var p = timed("accept",()->api.createPayment(pay,key));
        assertEquals(p.id(),timed("replay",()->api.createPayment(pay,key)).id());
        while (true) {
            var status = timed("status",()->api.payment(p.id())).status();
            if (!status.equals("PENDING")) { assertEquals("COMPLETED",status); break; }
            if(ms(start)>TIMEOUT*1000) { timeouts.incrementAndGet(); throw new TimeoutException("payment"); }
            MILLISECONDS.sleep(100);
        }
        sample("completion",ms(start));
        var part = new BigDecimal("0.03");
        var refund = timed("partial",()->api.refund(p.id(),part,key+"-r"));
        assertEquals(refund.id(),timed("refundReplay",()->api.refund(p.id(),part,key+"-r")).id());
        assertEquals(0,timed("full",()->api.refund(p.id())).amount().compareTo(new BigDecimal("0.07")));
        timed("paymentHistory",()->api.payments(a.wallet,0,20));
        timed("statement",()->api.transactions(a.wallet,"",LocalDate.now().minusDays(30),LocalDate.now().plusDays(1),0));
        journeys.incrementAndGet();
    }

    void drain() throws Exception {
        long start = System.nanoTime();
        while (count("select count(*) from transaction_schema.outbox_events where status<>'SUCCESS'")+
               count("select count(*) from transaction_schema.webhook_deliveries where status<>'DELIVERED'")>0) {
            if(ms(start)>TIMEOUT*1000) throw new TimeoutException("queue drain");
            MILLISECONDS.sleep(100);
        }
    }

    void verify() {
        long n = journeys.get();
        assertEquals(DATA+n,count("select count(*) from payment_schema.payments"));
        assertEquals(DATA+4*n+extra,count("select count(*) from transaction_schema.transfers"));
        assertEquals(2+5*n+extra,count("select count(*) from transaction_schema.outbox_events"));
        assertEquals(2*n,count("select count(*) from payment_schema.refunds"));
        assertEquals(n,count("""
            select count(*) from payment_schema.payments p where status='REFUNDED' and
            amount=(select sum(amount) from payment_schema.refunds where payment_id=p.id)
            """));
        assertEquals(0,count("""
            select count(*) from (select operation_id from transaction_schema.ledger_entries
            group by operation_id having sum(amount)<>0 or count(*)<>2 or count(distinct account_id)<>2) invalid
            """));
        assertEquals(2*(DATA+4*n+extra+2),count("select count(*) from transaction_schema.ledger_entries"));
        for(Actor a : List.of(left,right)) {
            var expected = BigDecimal.valueOf(100000L+(a==left?delta.get():-delta.get()),2);
            assertEquals(0,expected.compareTo(a.client.wallet(a.wallet).balance()));
            assertEquals(true,wallets.reconcile(a.wallet,decoder.decode(a.token)).get("reconciled"));
        }
        assertEquals(0,count("""
            select count(*) from transaction_schema.outbox_events e where status<>'SUCCESS' or not exists
            (select 1 from notification_schema.notifications n where n.event_key=e.event_key)
            """));
        assertEquals(0,rejected.get());
        assertEquals(received, new HashSet<>(db.queryForList(
            "select event_id from transaction_schema.webhook_deliveries where status='DELIVERED'",UUID.class)));
        assertEquals(7*((n-delta.get()-extra)/2)+extra,received.size());
    }

    static double percentile(double[] values, double rank) {
        return values.length==0?0:values[(int)Math.ceil(rank*values.length)-1];
    }
    static long gc() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(b->b.getCollectionTime()).sum();
    }

    void measure(int users,int round) throws Exception {
        samples.clear();
        failures.clear();
        timeouts.set(0);
        int old = journeys.get();
        long jobs = count("select count(*) from transaction_schema.outbox_events");
        var since = db.queryForObject("select clock_timestamp()",java.sql.Timestamp.class);
        var cpu = (com.sun.management.OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
        long beforeCpu=cpu.getProcessCpuTime(), beforeGc=gc();
        var stats = pool.getHikariPoolMXBean();
        AtomicInteger active=new AtomicInteger(),waiting=new AtomicInteger(),threads=new AtomicInteger();
        AtomicLong heap=new AtomicLong();
        var monitor=Executors.newSingleThreadScheduledExecutor();
        monitor.scheduleAtFixedRate(()->{
            active.accumulateAndGet(stats.getActiveConnections(),Math::max);
            waiting.accumulateAndGet(stats.getThreadsAwaitingConnection(),Math::max);
            threads.accumulateAndGet(ManagementFactory.getThreadMXBean().getThreadCount(),Math::max);
            heap.accumulateAndGet(ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed(),Math::max);
        },0,20,MILLISECONDS);
        var lockWaiters=new AtomicInteger();
        var observationError=new AtomicReference<Exception>();
        var observer=java.sql.DriverManager.getConnection(pool.getJdbcUrl(),pool.getUsername(),pool.getPassword());
        monitor.scheduleWithFixedDelay(()->{
            try(var statement=observer.createStatement();
                var rs=statement.executeQuery("select count(*) from pg_stat_activity where datname=current_database() and wait_event_type='Lock'")){
                rs.next();
                lockWaiters.accumulateAndGet(rs.getInt(1),Math::max);
            } catch(Exception e){observationError.set(e);}
        },0,50,MILLISECONDS);
        long start = System.nanoTime();
        var executor=Executors.newVirtualThreadPerTaskExecutor();
        var next=new AtomicInteger();
        var errors=new ConcurrentLinkedQueue<Throwable>();
        try {
            List<Future<?>> work = new ArrayList<>();
            for(int u=0;u<users;u++){
                int stagger=u*option("RAMP")*1000/users;
                work.add(executor.submit(()->{
                    MILLISECONDS.sleep(stagger);
                    while(ms(start)<option("DURATION")*1000L && errors.isEmpty()){
                        int index=next.getAndIncrement();
                        if(index>=REQUESTS) break;
                        try { journey(old+index); }
                        catch(Throwable e){errors.add(e);break;}
                    }
                    return null;
                }));
            }
            long deadline=start+SECONDS.toNanos(option("DURATION")+TIMEOUT*2L);
            for(var task:work) task.get(Math.max(1,deadline-System.nanoTime()),NANOSECONDS);
            drain();
        } finally {
            monitor.shutdown();
            monitor.awaitTermination(5,SECONDS);
            observer.close();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10,SECONDS));
        }
        double seconds=ms(start)/1000;
        double cores=(cpu.getProcessCpuTime()-beforeCpu)/1e9/seconds;
        long gcMillis=gc()-beforeGc;
        int completed=journeys.get()-old;
        long delivered=count("select count(*) from transaction_schema.outbox_events where status='SUCCESS'")-jobs;
        db.queryForList("""
            select 1000*extract(epoch from a.finished_at-e.created_at) from transaction_schema.webhook_deliveries d
            join transaction_schema.webhook_events e on e.id=d.event_id
            join transaction_schema.webhook_attempts a on a.delivery_id=d.id and a.attempt=d.attempts
            where d.created_at>=?
            """,Double.class,since).forEach(v->sample("webhook",v));
        db.queryForList("""
            select 1000*extract(epoch from published_at-created_at)
            from transaction_schema.outbox_events where created_at>=?
            """,Double.class,since).forEach(v->sample("queue",v));
        int success=samples.entrySet().stream().filter(e->!Set.of("webhook","completion","queue","dbCommit").contains(e.getKey()))
                .mapToInt(e->e.getValue().size()).sum();
        int failed=failures.values().stream().mapToInt(AtomicInteger::get).sum();
        var operations=new TreeSet<>(samples.keySet());
        operations.addAll(failures.keySet());
        for(String op:operations) {
            double[] values=samples.getOrDefault(op,new ConcurrentLinkedQueue<>()).stream()
                .mapToDouble(Double::doubleValue).sorted().toArray();
            var row=new LinkedHashMap<String,Object>();
            row.put("poll",POLL); row.put("users",users); row.put("round",round); row.put("scenario",op);
            row.put("success",values.length); row.put("failed",failures.getOrDefault(op,new AtomicInteger()).get());
            row.put("min",percentile(values,0.0000001)); row.put("mean",Arrays.stream(values).average().orElse(0));
            row.put("p50",percentile(values,.5)); row.put("p90",percentile(values,.9));
            row.put("p95",percentile(values,.95)); row.put("p99",percentile(values,.99)); row.put("max",percentile(values,1));
            row.put("seconds",seconds); row.put("requests",success+failed); row.put("timeouts",timeouts.get());
            row.put("errorPct",100.0*failed/Math.max(1,success+failed)); row.put("rps",(success+failed)/seconds);
            row.put("tps",completed/seconds); row.put("queuePerSecond",delivered/seconds);
            row.put("lockWaiters",lockWaiters.get()); row.put("active",active.get()); row.put("waiting",waiting.get()); row.put("threads",threads.get());
            row.put("heapMiB",heap.get()/1048576); row.put("cpuCores",cores); row.put("gcMs",gcMillis);
            rows.add(row);
        }
        json.writerWithDefaultPrettyPrinter().writeValue(OUTPUT.resolve("samples.json").toFile(),rows);
        if(!errors.isEmpty()) throw new AssertionError("Incomplete financial workflow",errors.peek());
        assertTrue(completed>=users,"Increase duration to allow a full wave");
        assertTrue(100.0*failed/Math.max(1,success+failed)<=option("ERROR"));
        assertNull(observationError.get());
        verify();
        System.out.printf("PASS users=%d round=%d payments=%d rps=%.2f tps=%.2f%n",users,round,completed,success/seconds,completed/seconds);
    }

    @Autowired org.springframework.transaction.support.TransactionTemplate tx;

    // Deliberately separate the fault drill from the normal timing distributions.
    void recoveryDrill(int width) throws Exception {
        var token=decoder.decode(left.token);
        var api=left.client;
        String key=UUID.randomUUID().toString();
        long start=System.nanoTime();
        var intent=new Movement(left.wallet,right.wallet,new BigDecimal("0.10"));
        api.transfer(new Movement(left.wallet,right.wallet,new BigDecimal("0.01")),key+"-transfer");
        delta.decrementAndGet();
        try(var workers=Executors.newVirtualThreadPerTaskExecutor()) {
            var gate=new CyclicBarrier(width);
            Callable<UUID> submit=()->{
                gate.await(TIMEOUT,SECONDS);
                return api.createPayment(intent,key).id();
            };
            var results=workers.invokeAll(Collections.nCopies(width,submit),TIMEOUT,SECONDS);
            UUID id=results.getFirst().get();
            for(var result:results) assertEquals(id,result.get());
            drain();
            assertEquals("COMPLETED",api.payment(id).status());
            Callable<UUID> refund=()->{
                gate.await(TIMEOUT,SECONDS);
                return api.refund(id,new BigDecimal("0.03"),key+"-partial").id();
            };
            var refunds=workers.invokeAll(Collections.nCopies(width,refund),TIMEOUT,SECONDS);
            UUID reversal=refunds.getFirst().get();
            for(var result:refunds) assertEquals(reversal,result.get());
            assertEquals(0,api.refund(id).amount().compareTo(new BigDecimal("0.07")));
            journeys.incrementAndGet();
        }
        // Commit the synthetic backlog and expired leases atomically before the workers can see it.
        tx.executeWithoutResult(status->{
            for(int i=0;i<width;i++){
                var operation=wallets.transfer(new WalletController.TransferRequest(
                        left.wallet,right.wallet,new BigDecimal("0.01")),key+"-lease-"+i,token);
                assertEquals(1,db.update("""
                    update transaction_schema.outbox_events set status='PROCESSING',claim_token=gen_random_uuid(),
                    processing_started_at=now()-interval '1 minute',lease_expires_at=now()-interval '1 second'
                    where event_key=? and status='PENDING'
                    """,operation.get("id").toString()));
            }
        });
        extra=width;
        delta.addAndGet(-width);
        drain();
        verify();
        json.writeValue(OUTPUT.resolve("recovery.json").toFile(),Map.of("clients",width,
                "expiredJobsRecovered",width,"elapsedMs",ms(start),"verified",true));
    }
    int extra;

    void plans() throws Exception {
        String wallet="'"+left.wallet+"'";
        var queries=Map.of(
            "balance","select * from wallet_schema.wallets where id="+wallet,
            "payments","select * from payment_schema.payments where source_wallet="+wallet+" order by created_at desc,id limit 20 offset 200",
            "history","select * from transaction_schema.transfers where source_wallet="+wallet+" or destination_wallet="+wallet+" order by created_at desc,id limit 20",
            "ledger","select * from transaction_schema.ledger_entries where account_id="+wallet+" order by created_at desc,id limit 100",
            "statement","select operation_id,created_at,amount from transaction_schema.ledger_entries where account_id="+wallet+" and created_at>now()-interval '30 days' and operation_id::text ilike '%%' order by created_at desc,id limit 25 offset 200",
            "reconciliation","select w.id,w.balance=sum(l.amount) from wallet_schema.wallets w left join transaction_schema.ledger_entries l on l.account_id=w.id::text group by w.id",
            "queue","select id from transaction_schema.outbox_events where (status in ('PENDING','RETRY') and available_at<=now()) or (status='PROCESSING' and lease_expires_at<now()) order by available_at,id limit 1 for update skip locked",
            "webhook","select d.id,e.body from transaction_schema.webhook_deliveries d join transaction_schema.webhook_subscriptions s on s.id=d.subscription_id join transaction_schema.webhook_events e on e.id=d.event_id where s.enabled and ((d.status in ('PENDING','RETRY') and d.due_at<=now()) or (d.status='PROCESSING' and d.lease_until<=now())) order by d.due_at,d.id limit 1 for update of d skip locked");
        for(var q:queries.entrySet()) Files.write(OUTPUT.resolve(q.getKey()+".txt"),
            db.queryForList("explain (analyze,buffers) "+q.getValue(),String.class));
    }

    @Test @Timeout(value=45,unit=MINUTES)
    void benchmark() throws Exception {
        assertEquals(env("PAYMENT_FIXTURE_PORT"),db.queryForObject("select inet_server_port()::text",String.class));
        assertEquals(0,count("select count(*) from wallet_schema.wallets"));
        java.net.ProxySelector.setDefault(java.net.http.HttpClient.Builder.NO_PROXY);
        auth=builder().build();
        try {
            left=actor(); right=actor();
            seed(); drain(); receiver(); listen();
            long start=System.nanoTime();
            do {left.client.wallet(left.wallet); MILLISECONDS.sleep(30);} while(ms(start)<1000L*option("WARMUP"));
            for(String level:env("BENCH_USERS").split(",")) {
                int users=Integer.parseInt(level);
                assertTrue(users<=option("MAX") && users<=REQUESTS && users<=500);
                for(int round=1;round<=option("ROUNDS");round++) measure(users,round);
            }
            plans();
            if(option("RECOVERY")==1) recoveryDrill(Arrays.stream(env("BENCH_USERS").split(","))
                    .mapToInt(Integer::parseInt).max().orElseThrow());
        } finally {
            if(server!=null) server.stop(0);
            clients.forEach(PaymentClient::close);
            auth.close();
        }
    }
}
