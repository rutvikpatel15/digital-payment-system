package com.rutvik.payment.local;

import java.math.BigDecimal;

final class MoneyPolicy {
   /** Expected pre-posting rejection. All other failures must escape settlement. */
   static final class Declined extends IllegalStateException {
     private Declined(String message) { super(message); }
   }
   private MoneyPolicy() {}
   static void requireAmount(BigDecimal value){
     if(value==null||value.signum()<=0||value.scale()>2||value.precision()-value.scale()>17)
       throw new IllegalArgumentException("Amount must fit positive INR numeric(19,2)");
   }
   static void authorize(BigDecimal value,BigDecimal available,BigDecimal spent,BigDecimal limit){
     requireAmount(value);
     if(available.compareTo(value)<0)throw new Declined("Insufficient balance");
     if(spent.add(value).compareTo(limit)>0)throw new Declined("Daily transfer limit exceeded");
   }
   static BigDecimal refund(BigDecimal paid,BigDecimal reversed,BigDecimal requested){
     BigDecimal remaining=paid.subtract(reversed);
     BigDecimal amount=requested==null?remaining:requested;
     requireAmount(amount);
     if(amount.compareTo(remaining)>0)throw new IllegalArgumentException("Refund exceeds remaining payment");
     return amount;
   }
 }
