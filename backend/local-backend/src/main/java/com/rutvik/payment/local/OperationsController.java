package com.rutvik.payment.local;

import java.util.*;
import org.springframework.web.bind.annotation.*;

 @RestController @RequestMapping("/api/v1/admin")
 public class OperationsController {

   private final OperationsService service;

   public OperationsController(OperationsService service) {
     this.service = service;
   }

   @GetMapping("/accounts")
   public List<Map<String,Object>> accounts() {
     return service.accounts();
   }

   @GetMapping("/analytics")
   public List<Map<String,Object>> analytics(@RequestParam(defaultValue="day") String period) {
     return service.analytics(period);
   }

   @GetMapping("/refunds")
   public List<Map<String,Object>> refunds() {
     return service.refunds();
   }

   @GetMapping("/reconciliation")
   public Map<String,Object> reconciliation() {
     return service.reconciliation();
   }
 }
