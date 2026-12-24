package com.example.feedback.common;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Hidden
public class ApiErrorController implements ErrorController {
  private final ApiErrorWriter errors;

  public ApiErrorController(ApiErrorWriter errors) {
    this.errors = errors;
  }

  @RequestMapping("${server.error.path:/error}")
  ResponseEntity<ApiError> error(HttpServletRequest request) {
    Object value = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
    HttpStatus status = value instanceof Integer number ? HttpStatus.resolve(number) : null;
    if (status == null || !status.isError()) {
      status = HttpStatus.INTERNAL_SERVER_ERROR;
    }
    String code =
        switch (status) {
          case BAD_REQUEST -> "VALIDATION_ERROR";
          case UNAUTHORIZED -> "AUTHENTICATION_FAILED";
          case FORBIDDEN -> "ACCESS_DENIED";
          case NOT_FOUND -> "RESOURCE_NOT_FOUND";
          default -> status.is5xxServerError() ? "INTERNAL_ERROR" : "VALIDATION_ERROR";
        };
    ApiError base =
        errors.create(
            request,
            status,
            code,
            status.is5xxServerError() ? "An unexpected error occurred" : status.getReasonPhrase(),
            Map.of());
    Object originalPath = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
    return ResponseEntity.status(status)
        .body(
            new ApiError(
                base.timestamp(),
                base.status(),
                base.code(),
                base.message(),
                originalPath instanceof String path ? path : base.path(),
                base.correlationId(),
                base.fieldErrors()));
  }
}
