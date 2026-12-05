package com.souldealers.crowdtracebackend.shared.exception;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Map;

import com.souldealers.crowdtracebackend.shared.NotFoundException;
import com.souldealers.crowdtracebackend.shared.ConflictException;
import com.souldealers.crowdtracebackend.shared.RateLimitExceededException;
import com.souldealers.crowdtracebackend.shared.FileAccessUnavailableException;
import com.souldealers.crowdtracebackend.shared.RateLimitUnavailableException;
import com.souldealers.crowdtracebackend.shared.UnauthorizedException;
import com.souldealers.crowdtracebackend.shared.ValidationException;
import com.souldealers.crowdtracebackend.shared.config.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.validation.FieldError;

import static com.souldealers.crowdtracebackend.shared.CustomMessages.*;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler({NoSuchElementException.class, NotFoundException.class})
    public ProblemDetail handleResourceNotFound(Exception exception, HttpServletRequest request) {
        return problem(
                HttpStatus.NOT_FOUND,
                "Resource not found",
                exception.getMessage(),
                "RESOURCE_NOT_FOUND",
                request);
    }

    /** An unmapped route. Spring's message names a "static resource", so it is not echoed. */
    @ExceptionHandler(NoResourceFoundException.class)
    public ProblemDetail handleNoResourceFound(NoResourceFoundException exception, HttpServletRequest request) {
        return problem(
                HttpStatus.NOT_FOUND,
                "Resource not found",
                RESOURCE_NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleInvalidRequest(IllegalArgumentException exception, HttpServletRequest request) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "Invalid request",
                exception.getMessage(),
                "INVALID_REQUEST",
                request);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ProblemDetail handleConflictException(
            IllegalStateException exception,
            HttpServletRequest request){

        return problem(
                HttpStatus.CONFLICT,
                "Conflict",
                exception.getMessage(),
                "CONFLICT",
                request
        );
    }

    @ExceptionHandler(ConflictException.class)
    public ProblemDetail handleConflict(ConflictException exception, HttpServletRequest request) {
        return problem(
                HttpStatus.CONFLICT,
                "Conflict",
                exception.getMessage(),
                "CONFLICT",
                request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {

        ProblemDetail problem = problem(
                HttpStatus.BAD_REQUEST,
                "Validation failed",
                VALIDATION_FAILED_MSG,
                "VALIDATION_FAILED",
                request
        );

        Map<String, List<String>> errors = new LinkedHashMap<>();

        for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
            String message = fieldError.getDefaultMessage() == null
                    ? "Invalid value"
                    : fieldError.getDefaultMessage();

            errors.computeIfAbsent(fieldError.getField(), ignored -> new ArrayList<>())
                    .add(message);
        }

        problem.setProperty("errors", errors);

        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleMalformedRequest(
            HttpMessageNotReadableException exception,
            HttpServletRequest request) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "Malformed request",
                MALFORMED_REQUEST_MSG,
                "MALFORMED_REQUEST",
                request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleInvalidRequestParameter(
            MethodArgumentTypeMismatchException exception,
            HttpServletRequest request) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "Invalid request",
                INVALID_REQUEST_PARAMETER_MSG,
                "INVALID_REQUEST",
                request);
    }

    @ExceptionHandler(ValidationException.class)
    public ProblemDetail handleValidation(
            ValidationException exception,
            HttpServletRequest request) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "Validation failed",
                exception.getMessage(),
                "VALIDATION_FAILED",
                request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail handleMaxUploadSizeExceeded(
            MaxUploadSizeExceededException exception,
            HttpServletRequest request) {
        return problem(
                HttpStatus.CONTENT_TOO_LARGE,
                "Payload too large",
                "The uploaded file exceeds the maximum allowed size",
                "PAYLOAD_TOO_LARGE",
                request);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ProblemDetail handleMissingRequestPart(
            MissingServletRequestPartException exception,
            HttpServletRequest request) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "Invalid request",
                "The required request part '" + exception.getRequestPartName() + "' is missing",
                "INVALID_REQUEST",
                request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ProblemDetail handleMissingRequestParameter(
            MissingServletRequestParameterException exception,
            HttpServletRequest request) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "Invalid request",
                "The required request parameter '" + exception.getParameterName() + "' is missing",
                "INVALID_REQUEST",
                request);
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ProblemDetail handleUnauthorized(UnauthorizedException exception, HttpServletRequest request) {
        log.warn("Unauthorized access attempt while processing {} {}",
                request.getMethod(), request.getRequestURI());
        return problem(
                HttpStatus.UNAUTHORIZED,
                "Unauthorized",
                exception.getMessage(),
                "UNAUTHORIZED",
                request);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleAuthenticationFailure(
            AuthenticationException exception,
            HttpServletRequest request) {
        log.warn("Authentication failed while processing {} {}",
                request.getMethod(), request.getRequestURI());
        return problem(
                HttpStatus.UNAUTHORIZED,
                "Unauthorized",
                UNAUTHORIZED_MSG,
                "UNAUTHORIZED",
                request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleForbidden(AccessDeniedException exception, HttpServletRequest request) {
        log.warn("Forbidden access attempt to {} {}", request.getMethod(), request.getRequestURI());
        return problem(
                HttpStatus.FORBIDDEN,
                "Forbidden",
                UNAUTHORIZED_MSG,
                "FORBIDDEN",
                request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException exception,
            HttpServletRequest request) {
        // The exception's headers (Allow, or Accept and Accept-Patch) tell the client what would work.
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .headers(exception.getHeaders())
                .body(problem(
                        HttpStatus.METHOD_NOT_ALLOWED,
                        "Method not allowed",
                        exception.getMessage(),
                        "METHOD_NOT_ALLOWED",
                        request));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException exception,
            HttpServletRequest request) {
        // The exception's headers (Allow, or Accept and Accept-Patch) tell the client what would work.
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .headers(exception.getHeaders())
                .body(problem(
                        HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                        "Unsupported media type",
                        exception.getMessage(),
                        "UNSUPPORTED_MEDIA_TYPE",
                        request));
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(
            Exception exception,
            HttpServletRequest request) {
        log.error("Unexpected error while processing {} {} (exceptionType={})",
                request.getMethod(), request.getRequestURI(), exception.getClass().getName());

        return problem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal server error",
                INTERNAL_SERVER_ERROR_MSG,
                "INTERNAL_ERROR",
                request);
    }

    /**
     * The only two handlers here that return ResponseEntity. A bare ProblemDetail
     * cannot carry headers, and a 429 without Retry-After is the most common
     * mistake in rate-limit implementations.
     */
    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ProblemDetail> handleRateLimitExceeded(
            RateLimitExceededException exception,
            HttpServletRequest request) {

        // The policy name is safe in logs and must never reach the response.
        log.warn("Rate limit exceeded on {} {} (policy={}, retryAfter={}s)",
                request.getMethod(), request.getRequestURI(),
                exception.policyName(), exception.retryAfterSeconds());

        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(exception.retryAfterSeconds()))
                .body(problem(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Too many requests",
                        RATE_LIMIT_EXCEEDED_MSG,
                        "RATE_LIMIT_EXCEEDED",
                        request));
    }

    @ExceptionHandler(FileAccessUnavailableException.class)
    public ResponseEntity<ProblemDetail> handleFileAccessUnavailable(
            FileAccessUnavailableException exception,
            HttpServletRequest request) {

        log.error("File storage cannot sign downloads on {} {}", request.getMethod(), request.getRequestURI());

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(problem(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Service unavailable",
                        exception.getMessage(),
                        "FILE_ACCESS_UNAVAILABLE",
                        request));
    }

    @ExceptionHandler(RateLimitUnavailableException.class)
    public ResponseEntity<ProblemDetail> handleRateLimitUnavailable(
            RateLimitUnavailableException exception,
            HttpServletRequest request) {

        log.error("Rate limit store unavailable on {} {} (exceptionType={})",
                request.getMethod(), request.getRequestURI(),
                exception.getClass().getName());

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "5")
                .body(problem(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Service unavailable",
                        RATE_LIMIT_UNAVAILABLE_MSG,
                        "RATE_LIMIT_UNAVAILABLE",
                        request));
    }

    private ProblemDetail problem(
            HttpStatus status,
            String title,
            String detail,
            String code,
            HttpServletRequest request) {

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);

        String correlationId = MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY);

        problem.setType(URI.create("urn:crowdtrace:problem:" + code.toLowerCase().replace('_', '-')));
        problem.setTitle(title);

        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code);

        problem.setProperty("correlationId", correlationId);
        return problem;
    }
}
