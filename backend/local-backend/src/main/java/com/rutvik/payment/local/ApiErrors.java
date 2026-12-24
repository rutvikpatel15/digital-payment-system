package com.rutvik.payment.local;

import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
public class ApiErrors {
  @ExceptionHandler(org.springframework.dao.EmptyResultDataAccessException.class)
   ResponseEntity<Map<String,Object>> missing() {
     return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error","Record not found","time",Instant.now().toString()));
   }
 
   @ExceptionHandler(org.springframework.dao.DuplicateKeyException.class)
   ResponseEntity<Map<String,Object>> duplicate() {
     return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error","Record already exists","time",Instant.now().toString()));
   }
 
   @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<Map<String,Object>> bad(IllegalArgumentException error) {
    return ResponseEntity.badRequest().body(Map.of("error",error.getMessage(),"time",Instant.now().toString()));
  }
  @ExceptionHandler(IllegalStateException.class)
  ResponseEntity<Map<String,Object>> conflict(IllegalStateException error) {
    return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error",error.getMessage(),"time",Instant.now().toString()));
  }
  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<Map<String,Object>> validation(MethodArgumentNotValidException error) {
    return ResponseEntity.badRequest().body(Map.of("error","Validation failed","time",Instant.now().toString()));
  }
}
