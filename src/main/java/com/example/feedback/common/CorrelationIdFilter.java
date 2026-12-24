package com.example.feedback.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {
  public static final String ATTRIBUTE = CorrelationIdFilter.class.getName() + ".id";
  public static final String HEADER = "X-Correlation-ID";
  private static final Logger log = LoggerFactory.getLogger(CorrelationIdFilter.class);

  public static String correlationId(HttpServletRequest request) {
    Object existing = request.getAttribute(ATTRIBUTE);
    if (existing instanceof String id) {
      return id;
    }
    String id = UUID.randomUUID().toString();
    request.setAttribute(ATTRIBUTE, id);
    return id;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String previous = MDC.get("correlationId");
    String id = correlationId(request);
    response.setHeader(HEADER, id);
    MDC.put("correlationId", id);
    long started = System.nanoTime();
    try {
      chain.doFilter(request, response);
    } finally {
      log.info(
          "HTTP method={} status={} durationMs={}",
          request.getMethod(),
          response.getStatus(),
          (System.nanoTime() - started) / 1_000_000);
      if (previous == null) {
        MDC.remove("correlationId");
      } else {
        MDC.put("correlationId", previous);
      }
    }
  }
}
