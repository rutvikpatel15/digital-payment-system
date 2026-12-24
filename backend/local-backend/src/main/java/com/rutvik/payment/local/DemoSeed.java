package com.rutvik.payment.local;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component @Profile("local") @ConditionalOnProperty(name="local.demo-seed",havingValue="true")
public class DemoSeed implements CommandLineRunner {
  private final JdbcTemplate db;
  private final PasswordEncoder encoder;
  private final TransactionTemplate transactions;
  @Value("${DEMO_PASSWORD:}") private String demoPassword;
  @Value("${ADMIN_PASSWORD:}") private String adminPassword;
  public DemoSeed(JdbcTemplate db,PasswordEncoder encoder,TransactionTemplate transactions) {
    this.db=db;this.encoder=encoder;this.transactions=transactions;
  }
  private UUID id(String value){return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));}
  @Override public void run(String... args) {
    if(demoPassword.length()<12||adminPassword.length()<12)throw new IllegalStateException("LOCAL_DEMO_SEED requires generated DEMO_PASSWORD and ADMIN_PASSWORD");
    transactions.executeWithoutResult(status->{
      UUID admin=id("payment-local-admin");
      db.update("INSERT INTO auth_schema.accounts(id,email,password_hash,role) VALUES(?,?,?,'ADMIN') ON CONFLICT(email) DO NOTHING",
        admin,"admin@payment.local",encoder.encode(adminPassword));
      db.update("INSERT INTO user_schema.user_profiles(id,display_name) VALUES(?,?) ON CONFLICT(id) DO NOTHING",admin,"Local Admin");
      for(int n=1;n<=10;n++){
        UUID user=id("payment-local-user-"+n);
        db.update("INSERT INTO auth_schema.accounts(id,email,password_hash,role) VALUES(?,?,?,'CUSTOMER') ON CONFLICT(email) DO NOTHING",
          user,"customer"+n+"@payment.local",encoder.encode(demoPassword));
        db.update("INSERT INTO user_schema.user_profiles(id,display_name) VALUES(?,?) ON CONFLICT(id) DO NOTHING",user,"Demo Customer "+n);
        UUID wallet=id("payment-local-wallet-"+n);
        db.update("INSERT INTO wallet_schema.wallets(id,owner_id,balance) VALUES(?,?,10000.00) ON CONFLICT(owner_id) DO NOTHING",wallet,user);
        db.update("INSERT INTO wallet_schema.wallet_balances(wallet_id,available) VALUES(?,10000.00) ON CONFLICT(wallet_id) DO NOTHING",wallet);
        db.update("INSERT INTO wallet_schema.payment_limits(owner_id,daily_limit) VALUES(?,100000.00) ON CONFLICT(owner_id) DO NOTHING",user);
        UUID deposit=id("payment-local-seed-deposit-"+n);
        int created=db.update("INSERT INTO transaction_schema.deposits(id,idempotency_key,wallet_id,amount) VALUES(?,?,?,10000.00) ON CONFLICT(idempotency_key) DO NOTHING",deposit,"seed-deposit-"+n,wallet);
        if(created>0){
          db.update("INSERT INTO transaction_schema.ledger_entries(id,operation_id,account_id,amount) VALUES(?,?,?,10000.00)",id("seed-credit-"+n),deposit,wallet.toString());
          db.update("INSERT INTO transaction_schema.ledger_entries(id,operation_id,account_id,amount) VALUES(?,?,?,-10000.00)",id("seed-clearing-"+n),deposit,"SYSTEM_CLEARING");
        }
      }
      for(int n=1;n<=50;n++){
        int from=(n-1)%10+1,to=n%10+1;
        UUID source=id("payment-local-wallet-"+from),target=id("payment-local-wallet-"+to),transfer=id("payment-local-transfer-"+n);
        int created=db.update("INSERT INTO transaction_schema.transfers(id,idempotency_key,source_wallet,destination_wallet,amount) VALUES(?,?,?,?,10.00) ON CONFLICT(idempotency_key) DO NOTHING",
          transfer,"seed-transfer-"+n,source,target);
        if(created>0){
          db.update("UPDATE wallet_schema.wallets SET balance=balance-10.00,version=version+1 WHERE id=?",source);
          db.update("UPDATE wallet_schema.wallets SET balance=balance+10.00,version=version+1 WHERE id=?",target);
          db.update("UPDATE wallet_schema.wallet_balances SET available=available-10.00 WHERE wallet_id=?",source);
          db.update("UPDATE wallet_schema.wallet_balances SET available=available+10.00 WHERE wallet_id=?",target);
          db.update("INSERT INTO transaction_schema.ledger_entries(id,operation_id,account_id,amount) VALUES(?,?,?,-10.00)",id("seed-debit-"+n),transfer,source.toString());
          db.update("INSERT INTO transaction_schema.ledger_entries(id,operation_id,account_id,amount) VALUES(?,?,?,10.00)",id("seed-credit-transfer-"+n),transfer,target.toString());
        }
      }
      for(int n=1;n<=10;n++){
         UUID user=id("payment-local-user-"+n),recipient=id("payment-local-wallet-"+(n%10+1));
         db.update("INSERT INTO wallet_schema.beneficiaries(id,owner_id,wallet_id,nickname) VALUES(?,?,?,?) ON CONFLICT DO NOTHING",id("beneficiary-"+n),user,recipient,"Demo Customer "+(n%10+1));
         db.update("INSERT INTO notification_schema.notifications(id,owner_id,event_key,topic,payload) VALUES(?,?,?,'wallet.opened','Demo wallet ready') ON CONFLICT DO NOTHING",id("welcome-"+n),user,"welcome-"+n);
       }
       UUID original=id("payment-local-transfer-1"),reverse=id("seed-reversal");
       UUID first=id("payment-local-wallet-1"),second=id("payment-local-wallet-2"),payment=id("seed-payment");
       if(db.update("INSERT INTO payment_schema.payments(id,idempotency_key,source_wallet,destination_wallet,amount,status,transfer_id) VALUES(?,'seed-original',?,?,10,'REFUNDED',?) ON CONFLICT DO NOTHING",payment,first,second,original)>0){
         db.update("INSERT INTO transaction_schema.transfers(id,idempotency_key,source_wallet,destination_wallet,amount) VALUES(?,'seed-reversal',?,?,10)",reverse,second,first);
         db.update("INSERT INTO payment_schema.refunds(id,payment_id,transfer_id,amount,status) VALUES(?,?,?,10,'COMPLETED')",id("seed-refund"),payment,reverse);
         for(UUID wallet:List.of(first,second)){
           int amount=wallet.equals(first)?10:-10;
           db.update("UPDATE wallet_schema.wallets SET balance=balance+?,version=version+1 WHERE id=?",amount,wallet);
           db.update("UPDATE wallet_schema.wallet_balances SET available=available+? WHERE wallet_id=?",amount,wallet);
           db.update("INSERT INTO transaction_schema.ledger_entries(id,operation_id,account_id,amount) VALUES(?,?,?,?)",UUID.randomUUID(),reverse,wallet.toString(),amount);
         }
       }
     });
  }
}
