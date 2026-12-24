package com.example.feedback.common;

import com.example.feedback.auth.DuplicateEmailException;
import jakarta.persistence.OptimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {
  private final ApiErrorWriter errors;

  public ApiExceptionHandler(ApiErrorWriter errors) {
    this.errors = errors;
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException exception,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    Map<String, String> fields = new LinkedHashMap<>();
    exception
        .getBindingResult()
        .getFieldErrors()
        .forEach(error -> fields.putIfAbsent(error.getField(), error.getDefaultMessage()));
    return response(
        request, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Request validation failed", fields);
  }

  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception exception,
      Object body,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    HttpStatus httpStatus = HttpStatus.valueOf(status.value());
    String code =
        switch (httpStatus) {
          case NOT_FOUND -> "RESOURCE_NOT_FOUND";
          case INTERNAL_SERVER_ERROR -> "INTERNAL_ERROR";
          default -> "VALIDATION_ERROR";
        };
    return new ResponseEntity<>(
        errors.create(
            ((ServletWebRequest) request).getRequest(),
            httpStatus,
            code,
            httpStatus.is5xxServerError()
                ? "An unexpected error occurred"
                : httpStatus.getReasonPhrase(),
            Map.of()),
        headers,
        httpStatus);
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ApiError> accessDenied(
      AccessDeniedException exception, HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
        .body(
            errors.create(
                request, HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Access is denied", Map.of()));
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ApiError> unexpected(Exception exception, HttpServletRequest request) {
    // Do not log exception messages: they may contain request data or database values.
    return ResponseEntity.internalServerError()
        .body(
            errors.create(
                request,
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "An unexpected error occurred",
                Map.of()));
  }

  @ExceptionHandler(AuthenticationException.class)
  ResponseEntity<ApiError> authenticationFailed(
      AuthenticationException exception, HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
        .body(
            errors.create(
                request,
                HttpStatus.UNAUTHORIZED,
                "AUTHENTICATION_FAILED",
                "Authentication failed",
                Map.of()));
  }

  @ExceptionHandler(DuplicateEmailException.class)
  ResponseEntity<ApiError> duplicateEmail(
      DuplicateEmailException exception, HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(
            errors.create(
                request,
                HttpStatus.CONFLICT,
                "DUPLICATE_RESOURCE",
                "Email is already registered",
                Map.of()));
  }

  @ExceptionHandler(ApiProblemException.class)
  ResponseEntity<ApiError> problem(ApiProblemException exception, HttpServletRequest request) {
    return ResponseEntity.status(exception.status())
        .body(
            errors.create(
                request, exception.status(), exception.code(), exception.getMessage(), Map.of()));
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<ApiError> integrity(
      DataIntegrityViolationException exception, HttpServletRequest request) {
    for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation
          && "uq_reviews_user_product_active".equals(violation.getConstraintName())) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(
                errors.create(
                    request,
                    HttpStatus.CONFLICT,
                    "DUPLICATE_RESOURCE",
                    "An active review for this product already exists",
                    Map.of()));
      }
      if (cause instanceof ConstraintViolationException violation
          && violation.getConstraintName() != null
          && Set.of("uq_categories_slug", "uq_products_sku")
              .contains(violation.getConstraintName())) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(
                errors.create(
                    request,
                    HttpStatus.CONFLICT,
                    "DUPLICATE_RESOURCE",
                    "Catalog identifier is already in use",
                    Map.of()));
      }
    }
    return unexpected(exception, request);
  }

  @ExceptionHandler({OptimisticLockingFailureException.class, OptimisticLockException.class})
  ResponseEntity<ApiError> concurrentModification(Exception exception, HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(
            errors.create(
                request,
                HttpStatus.CONFLICT,
                "CONCURRENT_MODIFICATION",
                "Resource was modified concurrently",
                Map.of()));
  }

  private ResponseEntity<Object> response(
      WebRequest request,
      HttpStatus status,
      String code,
      String message,
      Map<String, String> fields) {
    return ResponseEntity.status(status)
        .body(
            errors.create(
                ((ServletWebRequest) request).getRequest(), status, code, message, fields));
  }
}
