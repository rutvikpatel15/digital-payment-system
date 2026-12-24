package com.rutvik.payment.payment.exception;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestControllerAdvice public class PaymentExceptionHandler {
  @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Map<String,String>> invalid(IllegalArgumentException e){return ResponseEntity.badRequest().body(Map.of("error",e.getMessage()));}
  @ExceptionHandler(RuntimeException.class) ResponseEntity<Map<String,String>> failure(RuntimeException e){return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error","Payment processing failed"));}
}
