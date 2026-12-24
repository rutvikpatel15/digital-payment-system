package com.rutvik.payment.user.exception;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestControllerAdvice public class ProfileExceptionHandler {
  @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Map<String,String>> missing(IllegalArgumentException e){return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error",e.getMessage()));}
}
