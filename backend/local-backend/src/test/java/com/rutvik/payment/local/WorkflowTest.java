package com.rutvik.payment.local;

 import java.math.BigDecimal;
 import java.util.*;
 import org.junit.jupiter.api.Test;
 import org.springframework.jdbc.core.JdbcTemplate;
 import org.springframework.security.oauth2.jwt.Jwt;
 import org.springframework.web.server.ResponseStatusException;
 import static org.assertj.core.api.Assertions.*;
 import static org.mockito.Mockito.*;
 
 class WorkflowTest {
   private final JdbcTemplate db = mock(JdbcTemplate.class);
   private final UUID user = UUID.randomUUID();
   private final Jwt jwt = Jwt.withTokenValue("test").header("alg","none").subject(user.toString()).claim("role","CUSTOMER").build();
 
   private final PaymentRepository repo = mock(PaymentRepository.class);
   private final WalletService service = new WalletService(db,repo);
 
   @Test void customerCannotResolveDisputes() {
     var request = new WalletController.Resolution(true,"Approved");
     assertThatThrownBy(() -> service.resolve(UUID.randomUUID(),request,jwt))
         .isInstanceOfSatisfying(ResponseStatusException.class,e -> assertThat(e.getStatusCode().value()).isEqualTo(403));
     verifyNoInteractions(db,repo);
   }
 
   @Test void terminalSettlementRedeliveryHasNoSideEffects() {
     UUID id = UUID.randomUUID();
     when(repo.lock(id)).thenReturn(Map.of("status","COMPLETED"));
     assertThat(service.settle(id)).isEqualTo("payment.COMPLETED");
     verify(repo).lock(id);
     verifyNoMoreInteractions(repo);
     verifyNoInteractions(db);
   }
 
   @Test void missingFundsPreventPosting() {
     UUID id=UUID.randomUUID(), source=UUID.randomUUID(), destination=UUID.randomUUID();
     when(repo.lock(id)).thenReturn(Map.of("status","PENDING","source_wallet",source,"destination_wallet",destination,"amount",BigDecimal.TEN));
     when(repo.lockFunds(source,destination)).thenReturn(new PaymentRepository.Funds(BigDecimal.ONE,BigDecimal.TEN,BigDecimal.ZERO));
     assertThat(service.settle(id)).isEqualTo("payment.failed");
     verify(repo,never()).post(any(),anyString(),any(),any(),any());
   }
 }
