package com.nexus.core.common;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(CoreException.class)
    public ResponseEntity<Map<String, Object>> handleCoreException(
            CoreException ex,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(ex.getHttpStatus()).body(Map.of(
                "error_code", ex.getErrorCode().name(),
                "message", ex.getMessage(),
                "request_id", resolveRequestId(request)
        ));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(
            MethodArgumentNotValidException ex,
            HttpServletRequest request
    ) {
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return ResponseEntity.badRequest().body(Map.of(
                "error_code", ErrorCode.VALIDATION_ERROR.name(),
                "message", details,
                "request_id", resolveRequestId(request)
        ));
    }

    private String resolveRequestId(HttpServletRequest request) {
        Object attr = request.getAttribute(RequestContext.ATTR_REQUEST_ID);
        return attr != null ? attr.toString() : "";
    }
}
