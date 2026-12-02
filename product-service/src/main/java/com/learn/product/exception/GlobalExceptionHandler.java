package com.learn.product.exception;

import com.learn.product.config.RequestHeaders;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String UNEXPECTED_ERROR_MESSAGE = "Unexpected error. Please try again later";
    private static final String CONCURRENT_UPDATE_MESSAGE =
            "The resource was changed by another request. Reload it and try again";

    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.NOT_FOUND, ex.getMessage(), request);
    }

    @ExceptionHandler({DuplicateResourceException.class, ResourceInUseException.class})
    ResponseEntity<ErrorResponse> handleConflict(RuntimeException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    // Optimistic locking: the row's version changed between our read and our write
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ErrorResponse> handleOptimisticLock(HttpServletRequest request) {
        return buildResponse(HttpStatus.CONFLICT, CONCURRENT_UPDATE_MESSAGE, request);
    }

    // Safety net for a race that slips past the service level duplicate check
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorResponse> handleIntegrityViolation(HttpServletRequest request) {
        return buildResponse(HttpStatus.CONFLICT, "Request conflicts with existing data", request);
    }

    // Covers @Valid request bodies and @Valid query parameter objects such as ProductSearchCriteria
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String message = ex.getBindingResult().getAllErrors().stream()
                .map(GlobalExceptionHandler::describe)
                .collect(Collectors.joining(", "));
        return buildResponse(HttpStatus.BAD_REQUEST, message, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> handleUnreadableBody(HttpServletRequest request) {
        return buildResponse(HttpStatus.BAD_REQUEST, "Request body is missing or not valid JSON", request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.BAD_REQUEST, "Invalid value for parameter " + ex.getName(), request);
    }

    // An unknown field in ?sort=, for example sort=colour. Without this handler it would be a 500
    @ExceptionHandler(PropertyReferenceException.class)
    ResponseEntity<ErrorResponse> handleUnknownSortProperty(PropertyReferenceException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.BAD_REQUEST, "Unknown sort property " + ex.getPropertyName(), request);
    }

    // Catch-all: must come last in intent. It must not turn Spring's own 404, 405 and 415 into 500
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        if (ex instanceof org.springframework.web.ErrorResponse frameworkError) {
            HttpStatus status = HttpStatus.valueOf(frameworkError.getStatusCode().value());
            return buildResponse(status, frameworkError.getBody().getDetail(), request);
        }
        // Full detail goes to the log only. The client gets a generic message so internals do not leak
        log.error("Unhandled exception for {} {}", request.getMethod(), request.getRequestURI(), ex);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, UNEXPECTED_ERROR_MESSAGE, request);
    }

    // A field error names its field. A class level error, such as @ValidPriceRange, has only a message
    private static String describe(ObjectError error) {
        if (!(error instanceof FieldError fieldError)) {
            return error.getDefaultMessage();
        }
        // A binding failure is a type conversion error such as minPrice=abc. Its default message names Java classes
        if (fieldError.isBindingFailure()) {
            return fieldError.getField() + " has an invalid value";
        }
        return fieldError.getField() + " " + fieldError.getDefaultMessage();
    }

    private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, String message, HttpServletRequest request) {
        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),
                message,
                request.getRequestURI(),
                request.getHeader(RequestHeaders.CORRELATION_ID));
        return ResponseEntity.status(status).body(body);
    }
}
