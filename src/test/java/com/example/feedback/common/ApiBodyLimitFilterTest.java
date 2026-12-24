package com.example.feedback.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ApiBodyLimitFilterTest {
  private final ApiBodyLimitFilter filter =
      new ApiBodyLimitFilter(
          new ApiErrorWriter(
              JsonMapper.builder().addModule(new JavaTimeModule()).build(), Clock.systemUTC()));

  @Test
  void unknownLengthCannotBypassLimit() throws Exception {
    var request =
        new MockHttpServletRequest("POST", "/api/v1/auth/register") {
          @Override
          public long getContentLengthLong() {
            return -1;
          }
        };
    request.setServletPath("/api/v1/auth/register");
    request.setContent(new byte[ApiBodyLimitFilter.MAX_BYTES + 1]);
    var response = new MockHttpServletResponse();
    AtomicBoolean invoked = new AtomicBoolean();
    filter.doFilter(request, response, (req, res) -> invoked.set(true));
    assertThat(invoked).isFalse();
    assertThat(response.getStatus()).isEqualTo(400);
    assertThat(response.getContentAsString()).contains("VALIDATION_ERROR", "16384");
  }

  @Test
  void boundedBodyIsPreservedForController() throws Exception {
    var request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
    request.setServletPath("/api/v1/auth/login");
    byte[] bytes =
        "{\"email\":\"demo@example.test\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    request.setContent(bytes);
    AtomicBoolean invoked = new AtomicBoolean();
    filter.doFilter(
        request,
        new MockHttpServletResponse(),
        (req, res) -> {
          invoked.set(true);
          assertThat(req.getInputStream().readAllBytes()).isEqualTo(bytes);
        });
    assertThat(invoked).isTrue();
  }
}
