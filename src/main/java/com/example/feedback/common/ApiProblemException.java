package com.example.feedback.common;

import org.springframework.http.HttpStatus;

public class ApiProblemException extends RuntimeException {
  private final HttpStatus status;
  private final String code;

  public ApiProblemException(HttpStatus status, String code, String message) {
    super(message);
    this.status = status;
    this.code = code;
  }

  public HttpStatus status() {
    return status;
  }

  public String code() {
    return code;
  }

  public static ApiProblemException notFound(String message) {
    return new ApiProblemException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", message);
  }

  public static ApiProblemException invalidFilter() {
    return new ApiProblemException(
        HttpStatus.BAD_REQUEST, "INVALID_FILTER", "Invalid catalog query parameters");
  }

  public static ApiProblemException emptyPatch() {
    return new ApiProblemException(
        HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "At least one mutable field is required");
  }
}
