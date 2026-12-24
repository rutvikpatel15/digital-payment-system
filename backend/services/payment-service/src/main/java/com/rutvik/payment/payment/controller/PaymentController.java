package com.rutvik.payment.payment.controller;

import com.rutvik.payment.payment.dto.PaymentRequest;
import com.rutvik.payment.payment.entity.Payment;
import com.rutvik.payment.payment.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController @RequestMapping("/api/v1/payments") public class PaymentController {
  private final PaymentService service;
  public PaymentController(PaymentService service){this.service=service;}
  @PostMapping public Payment pay(@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody PaymentRequest request){return service.pay(key,request);}
  @GetMapping("/{id}") public Payment get(@PathVariable UUID id){return service.get(id);}
  @PostMapping("/{id}/refund") public Payment refund(@PathVariable UUID id){return service.refund(id);}
  @GetMapping public Page<Payment> history(@RequestParam UUID walletId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.history(walletId,page,size);}
}
