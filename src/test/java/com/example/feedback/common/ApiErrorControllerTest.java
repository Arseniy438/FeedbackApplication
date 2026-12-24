package com.example.feedback.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.RequestDispatcher;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ApiErrorControllerTest {
  private final ApiErrorController controller =
      new ApiErrorController(new ApiErrorWriter(new ObjectMapper(), Clock.systemUTC()));

  @Test
  void containerErrorPreservesOriginalPathWithoutLeakingException() {
    var request = new MockHttpServletRequest("GET", "/error");
    request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 404);
    request.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, "/missing");
    request.setAttribute(
        RequestDispatcher.ERROR_EXCEPTION, new RuntimeException("sensitive-value"));
    var response = controller.error(request);
    assertThat(response.getStatusCode().value()).isEqualTo(404);
    assertThat(response.getBody().path()).isEqualTo("/missing");
    assertThat(response.getBody().code()).isEqualTo("RESOURCE_NOT_FOUND");
    assertThat(response.getBody().fieldErrors()).isEmpty();
    assertThat(response.getBody().message()).doesNotContain("sensitive-value");
  }

  @Test
  void unknownErrorStatusDefaultsToSanitizedInternalError() {
    var response = controller.error(new MockHttpServletRequest("GET", "/error"));
    assertThat(response.getStatusCode().value()).isEqualTo(500);
    assertThat(response.getBody().code()).isEqualTo("INTERNAL_ERROR");
    assertThat(response.getBody().message()).isEqualTo("An unexpected error occurred");
  }
}
