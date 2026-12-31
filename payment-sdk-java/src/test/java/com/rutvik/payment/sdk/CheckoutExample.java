package com.rutvik.payment.sdk;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.UUID;
import static com.rutvik.payment.sdk.PaymentClient.*;

/** A disposable two-customer example. Never accept a remote origin or log tokens. */
public final class CheckoutExample {
    private static String key() { return UUID.randomUUID().toString(); }

    private static Builder configured(String origin) {
        return PaymentClient.builder().baseUrl(origin).connectTimeout(Duration.ofSeconds(3))
                .requestTimeout(Duration.ofSeconds(10)).maxRetries(1);
    }

    // Wallet creation and funding are HTTP operations outside the SDK.
    private static UUID post(HttpClient http,String origin,String path,String token) throws Exception {
        var request=HttpRequest.newBuilder(URI.create(origin+"/api/v1/"+path))
                .timeout(Duration.ofSeconds(10)).header("Authorization","Bearer "+token)
                .header("Idempotency-Key",key()).POST(HttpRequest.BodyPublishers.noBody()).build();
        var response=http.send(request,HttpResponse.BodyHandlers.ofByteArray());
        if(response.statusCode()!=200) throw new IllegalStateException("Setup HTTP "+response.statusCode());
        return UUID.fromString(new ObjectMapper().readTree(response.body()).required("id").asText());
    }

    public static UUID run(String origin,Path output) throws Exception {
        if(!origin.matches("http://(127[.]0[.]0[.]1|localhost):[0-9]{1,5}"))
            throw new IllegalArgumentException("Supply a loopback origin");
        var credentials=new Credentials(key()+"@example.test",key());
        try(var http=HttpClient.newHttpClient();var auth=configured(origin).build()){
            auth.register(credentials);
            var session=auth.refresh(new Refresh(auth.login(credentials).refreshToken()));
            var other=auth.register(new Credentials(key()+"@example.test",key()));
            try(var buyer=configured(origin).accessToken(session.accessToken()).build();
                var seller=configured(origin).accessToken(other.accessToken()).build()){
                UUID source=post(http,origin,"wallets?ownerId="+buyer.me().id(),session.accessToken());
                UUID destination=post(http,origin,"wallets?ownerId="+seller.me().id(),other.accessToken());
                post(http,origin,"wallets/"+source+"/deposits?amount=100",session.accessToken());
                buyer.transfer(new Movement(source,destination,BigDecimal.ONE),key());
                String order=key();
                var movement=new Movement(source,destination,BigDecimal.TEN);
                UUID id=buyer.createPayment(movement,order).id();
                if(!buyer.createPayment(movement,order).id().equals(id)) throw new IllegalStateException("Replay mismatch");
                var deadline=Instant.now().plusSeconds(25);
                while("PENDING".equals(buyer.payment(id).status()) && Instant.now().isBefore(deadline))
                    Thread.sleep(150);
                if(!"COMPLETED".equals(buyer.payment(id).status())) throw new IllegalStateException("Check payment "+id);
                buyer.refund(id,new BigDecimal("2.50"),key());
                var history=buyer.refunds(id,0,10);
                if(history.refunds().size()!=1 || history.remainingRefundable().compareTo(new BigDecimal("7.50"))!=0)
                    throw new IllegalStateException("Check partial refund "+id);
                buyer.refund(id);
                if(buyer.refunds(id,0,10).refunds().size()!=2) throw new IllegalStateException("Check refunds "+id);
                var check=HttpRequest.newBuilder(URI.create(origin+"/api/v1/wallets/"+source+"/reconciliation"))
                    .timeout(Duration.ofSeconds(5)).header("Authorization","Bearer "+session.accessToken()).build();
                var result=http.send(check,HttpResponse.BodyHandlers.ofByteArray());
                if(result.statusCode()!=200 || !new ObjectMapper().readTree(result.body()).required("reconciled").asBoolean())
                    throw new IllegalStateException("Wallet mismatch");
                var today=LocalDate.now();
                if(!"REFUNDED".equals(buyer.payment(id).status()) ||
                        buyer.wallet(source).balance().compareTo(new BigDecimal("99"))!=0 ||
                        buyer.transactions(source,"",today.minusDays(1),today.plusDays(1),0).size()!=5)
                    throw new IllegalStateException("Unexpected statement");
                Files.createDirectories(output);
                Files.write(output.resolve(id+".pdf"),buyer.receipt(id),StandardOpenOption.CREATE_NEW);
                buyer.logout(new Refresh(session.refreshToken()));
                return id;
            }
        } catch(PaymentException.Api error){
            System.err.println("HTTP "+error.status()+" request "+error.requestId());
            throw error;
        } catch(PaymentException.Transport error){
            System.err.println("Check history before retrying a write");
            throw error;
        }
    }

    public static void main(String[] args) throws Exception {
        if(args.length!=1) throw new IllegalArgumentException("Supply the local API origin without /api/v1");
        System.out.println("Refunded payment and saved receipt in target/receipts for "+run(args[0],Path.of("target/receipts")));
    }
}
