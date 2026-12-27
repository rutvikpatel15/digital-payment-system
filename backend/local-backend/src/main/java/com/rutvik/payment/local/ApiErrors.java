package com.rutvik.payment.local;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiErrors {
    private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);

    public record Failure(String error, String time) {}

    private ResponseEntity<Failure> response(HttpStatus status, String message, Exception cause) {
        log.atWarn().addKeyValue("status", status.value()).addKeyValue("exception", cause.getClass().getSimpleName())
                .log("API request rejected");
        return ResponseEntity.status(status).body(new Failure(message, Instant.now().toString()));
    }

    @ExceptionHandler(EmptyResultDataAccessException.class)
    ResponseEntity<Failure> missing(EmptyResultDataAccessException failure) {
        return response(HttpStatus.NOT_FOUND, "Record not found", failure);
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<Failure> duplicate(DuplicateKeyException failure) {
        return response(HttpStatus.CONFLICT, "Record already exists", failure);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Failure> bad(IllegalArgumentException failure) {
        return response(HttpStatus.BAD_REQUEST, failure.getMessage(), failure);
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<Failure> conflict(IllegalStateException failure) {
        return response(HttpStatus.CONFLICT, failure.getMessage(), failure);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, MethodArgumentTypeMismatchException.class,
            MissingRequestHeaderException.class, MissingServletRequestParameterException.class,
            HttpMessageNotReadableException.class})
    ResponseEntity<Failure> validation(Exception failure) {
        return response(HttpStatus.BAD_REQUEST, "Validation failed", failure);
    }
}
