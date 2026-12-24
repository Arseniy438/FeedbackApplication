package com.example.feedback.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

@Component
public class ApiErrorWriter {
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public ApiErrorWriter(ObjectMapper objectMapper, Clock clock) {
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  public ApiError create(
      HttpServletRequest request,
      HttpStatus status,
      String code,
      String message,
      Map<String, String> fieldErrors) {
    return new ApiError(
        clock.instant(),
        status.value(),
        code,
        message,
        request.getRequestURI(),
        CorrelationIdFilter.correlationId(request),
        Map.copyOf(fieldErrors));
  }

  public void write(
      HttpServletRequest request,
      HttpServletResponse response,
      HttpStatus status,
      String code,
      String message)
      throws IOException {
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setHeader(CorrelationIdFilter.HEADER, CorrelationIdFilter.correlationId(request));
    objectMapper.writeValue(
        response.getOutputStream(), create(request, status, code, message, Map.of()));
  }
}
