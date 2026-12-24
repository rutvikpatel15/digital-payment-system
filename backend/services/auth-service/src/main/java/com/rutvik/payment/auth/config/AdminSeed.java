package com.rutvik.payment.auth.config;

import com.rutvik.payment.auth.entity.Account;
import com.rutvik.payment.auth.repository.AccountRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.Locale;

@Configuration public class AdminSeed {
  @Bean ApplicationRunner optionalAdmin(AccountRepository accounts,PasswordEncoder passwords,@Value("${ADMIN_EMAIL:}") String email,@Value("${ADMIN_PASSWORD:}") String password){
    return args->{
      if(email.isBlank()&&password.isBlank())return;
      if(email.isBlank()||password.length()<12)throw new IllegalArgumentException("ADMIN_EMAIL and 12+ character ADMIN_PASSWORD are required together");
      String normalized=email.trim().toLowerCase(Locale.ROOT);
      if(accounts.findByEmail(normalized).isEmpty())accounts.save(new Account(normalized,passwords.encode(password),"ADMIN"));
    };
  }
}
