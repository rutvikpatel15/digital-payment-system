package com.rutvik.payment.local;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class LocalApplication {
  @org.springframework.context.annotation.Bean
   org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy verifyDatabase(org.springframework.core.env.Environment env){
     return flyway->{
       boolean test=env.acceptsProfiles(org.springframework.core.env.Profiles.of("test"));
       try(var connection=flyway.getConfiguration().getDataSource().getConnection()){
         String actual=connection.getCatalog();
         if(test && !"digital_payment_test_db".equals(actual) || !test && "digital_payment_test_db".equals(actual))
           throw new IllegalStateException("Database/profile mismatch");
       }catch(java.sql.SQLException e){throw new IllegalStateException("Cannot verify database",e);}
       flyway.migrate();
     };
   }
   public static void main(String[] args) { SpringApplication.run(LocalApplication.class,args); }
}
