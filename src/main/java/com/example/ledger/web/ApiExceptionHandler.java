package com.example.ledger.web;

import com.example.ledger.exception.IdempotencyConflictException;
import com.example.ledger.exception.RequestValidationException;
import com.example.ledger.exception.TransactionConflictException;
import com.example.ledger.service.ValidationService;
import com.example.ledger.web.dto.ApiResult;
import com.example.ledger.web.dto.CreateTransactionRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private static final String VALIDATION_FAILED = "Validation failed";

    private final ValidationService validation;

    public ApiExceptionHandler(ValidationService validation) {
        this.validation = validation;
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(e -> errors.putIfAbsent(e.getField(), e.getDefaultMessage()));
        if (ex.getBindingResult().getTarget() instanceof CreateTransactionRequest req) {
            validation.findErrors(req).forEach(errors::putIfAbsent);
        }
        return ResponseEntity.badRequest().body(invalid(errors));
    }

    private static <T> ApiResult<T> invalid(Map<String, String> errors) {
        log.debug("Request had invalid fields {}", errors.keySet());
        return ApiResult.error(VALIDATION_FAILED, errors);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        String reason = status != null ? status.getReasonPhrase() : "Error";
        String detail = ex instanceof ResponseStatusException rse ? rse.getReason()
                : body instanceof ProblemDetail pd ? pd.getDetail() : null;
        String message = statusCode.is5xxServerError() || detail == null ? reason : detail;
        if (statusCode.is5xxServerError()) {
            log.error("Request failed inside Spring MVC: {}", ex.toString());
        }
        return new ResponseEntity<>(ApiResult.error(message), headers, statusCode);
    }

    @ExceptionHandler(RequestValidationException.class)
    ResponseEntity<ApiResult<Void>> handleRequestValidation(RequestValidationException ex) {
        return ResponseEntity.badRequest().body(invalid(ex.getErrors()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiResult<Void>> handleConstraint(ConstraintViolationException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getConstraintViolations().forEach(v -> errors.put(v.getPropertyPath().toString(), v.getMessage()));
        return ResponseEntity.badRequest().body(invalid(errors));
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiResult<Void>> handleBadRequest(Exception ex) {
        String message = ex instanceof IllegalArgumentException ? ex.getMessage() : "Invalid request parameter";
        return ResponseEntity.badRequest().body(ApiResult.error(message));
    }

    @ExceptionHandler({IdempotencyConflictException.class, TransactionConflictException.class})
    ResponseEntity<ApiResult<Void>> handleConflict(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResult.error(ex.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiResult<Void>> handleUnexpected(Exception ex) {
        log.error("Something broke while handling a request", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResult.error("Internal server error"));
    }
}
