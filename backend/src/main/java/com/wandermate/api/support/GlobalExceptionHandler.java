package com.wandermate.api.support;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestControllerAdvice
public class GlobalExceptionHandler {
    record ErrorBody(ErrorDetail error) {}
    record ErrorDetail(String code, String message, List<String> details, String requestId) {}

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorBody> api(ApiException ex, HttpServletRequest request) {
        return ResponseEntity.status(ex.status).body(body(ex.code, ex.getMessage(), List.of(), request));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorBody> validation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        var details = ex.getBindingResult().getFieldErrors().stream()
            .map(error -> error.getField() + ": " + error.getDefaultMessage()).toList();
        return ResponseEntity.unprocessableEntity().body(body("VALIDATION_FAILED", "请求数据校验失败", details, request));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorBody> unexpected(Exception ex, HttpServletRequest request) {
        return ResponseEntity.internalServerError().body(body("INTERNAL_ERROR", "服务器内部错误", List.of(), request));
    }

    private ErrorBody body(String code, String message, List<String> details, HttpServletRequest request) {
        String requestId = Optional.ofNullable(request.getHeader("X-Request-Id")).orElseGet(() -> UUID.randomUUID().toString());
        return new ErrorBody(new ErrorDetail(code, message, details, requestId));
    }
}
