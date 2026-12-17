package com.watchparty.core.api;

import com.watchparty.contracts.errors.ErrorCode;
import com.watchparty.contracts.errors.WatchPartyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(WatchPartyException.class)
    public ResponseEntity<Map<String, Object>> handleWatchPartyException(WatchPartyException ex) {
        HttpStatus status = switch (ex.getErrorCode()) {
            case ERR_SUBSCRIPTION_REQUIRED -> HttpStatus.FORBIDDEN;
            case ERR_ROOM_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case ERR_ROOM_CAPACITY_EXCEEDED -> HttpStatus.CONFLICT;
            case ERR_PRIMARY_DEVICE_REQUIRED, ERR_STALE_OWNERSHIP_EPOCH, ERR_MAX_HOST_DEVICES_EXCEEDED, ERR_PARTICIPANT_DEVICE_LIMIT -> HttpStatus.FORBIDDEN;
            case ERR_UNAUTHORIZED, ERR_INVALID_TICKET -> HttpStatus.UNAUTHORIZED;
            case ERR_INVALID_INVITATION -> HttpStatus.FORBIDDEN;
            case ERR_RATE_LIMIT_EXCEEDED -> HttpStatus.TOO_MANY_REQUESTS;
            case ERR_INVALID_PHONE_FORMAT, ERR_INVALID_MESSAGE_PAYLOAD -> HttpStatus.BAD_REQUEST;
            default -> HttpStatus.BAD_REQUEST;
        };

        Map<String, Object> body = new HashMap<>();
        body.put("errorCode", ex.getErrorCode().name());
        body.put("message", ex.getMessage());
        body.put("status", status.value());
        body.put("timestamp", Instant.now().toString());

        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidationException(MethodArgumentNotValidException ex) {
        StringBuilder sb = new StringBuilder();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            sb.append(fe.getField()).append(": ").append(fe.getDefaultMessage()).append("; ");
        }

        Map<String, Object> body = new HashMap<>();
        body.put("errorCode", ErrorCode.ERR_INVALID_MESSAGE_PAYLOAD.name());
        body.put("message", sb.toString().trim());
        body.put("status", HttpStatus.BAD_REQUEST.value());
        body.put("timestamp", Instant.now().toString());

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneralException(Exception ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("errorCode", "ERR_INTERNAL_SERVER_ERROR");
        body.put("message", ex.getMessage());
        body.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());
        body.put("timestamp", Instant.now().toString());

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }
}
