package com.rutvik.payment.local;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MoneyPolicyTest {
  @Test void permitsExactLimitAndLastRupee(){
     MoneyPolicy.authorize(BigDecimal.ONE,BigDecimal.ONE,new BigDecimal("9.00"),BigDecimal.TEN);
   }
   @Test void onePaisaOverLimitIsRejected(){
     assertThrows(IllegalStateException.class,()->MoneyPolicy.authorize(new BigDecimal("1.01"),BigDecimal.TEN,new BigDecimal("9"),BigDecimal.TEN));
   }
   @Test void insufficientBalance(){
     assertThrows(IllegalStateException.class,()->MoneyPolicy.authorize(BigDecimal.ONE,BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.TEN));
   }
   @Test void invalidAmounts(){
     for(String amount:new String[]{"0","-0.01","1.001","1E+17"})assertThrows(IllegalArgumentException.class,()->MoneyPolicy.requireAmount(new BigDecimal(amount)));
   }
  @Test void refundCannotExceedRemainingAmount(){
     assertThrows(IllegalArgumentException.class,()->MoneyPolicy.refund(BigDecimal.TEN,new BigDecimal("8.00"),new BigDecimal("2.01")));
     assertEquals(new BigDecimal("2.00"),MoneyPolicy.refund(BigDecimal.TEN,new BigDecimal("8.00"),null));
   }
 }
 