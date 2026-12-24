package com.example.feedback.config;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.feedback.auth.AuthService;
import com.example.feedback.auth.DatabaseJwtAuthenticationConverter;
import com.example.feedback.catalog.CatalogService;
import com.example.feedback.common.ApiErrorWriter;
import com.example.feedback.common.CorrelationIdFilter;
import com.example.feedback.review.ReviewService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest
@Import({
  SecurityConfig.class,
  ApplicationConfig.class,
  ApiErrorWriter.class,
  com.example.feedback.csv.ReviewCsvWriter.class
})
class SecurityConfigTest {
  @Autowired MockMvc mvc;
  @MockitoBean AuthService auth;
  @MockitoBean DatabaseJwtAuthenticationConverter authenticationConverter;
  @MockitoBean JwtDecoder decoder;
  @MockitoBean CatalogService catalog;
  @MockitoBean ReviewService reviews;
  @MockitoBean com.example.feedback.review.ReviewExportQuery exportQuery;

  @Test
  void businessRoutesAreClosedWithoutRedirectOrSession() throws Exception {
    mvc.perform(get("/api/v1/reviews"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().doesNotExist("Location"))
        .andExpect(header().doesNotExist("Set-Cookie"))
        .andExpect(header().exists(CorrelationIdFilter.HEADER))
        .andExpect(jsonPath("$.status").value(401))
        .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"))
        .andExpect(jsonPath("$.path").value("/api/v1/reviews"))
        .andExpect(jsonPath("$.fieldErrors").isEmpty());
  }

  @Test
  void authenticatedPrincipalCannotBypassFoundationDenyAll() throws Exception {
    mvc.perform(get("/api/v1/reviews/export").with(user("synthetic").roles("CUSTOMER")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
  }

  @Test
  void apiPostUsesAuthenticationErrorAndNotCsrfError() throws Exception {
    mvc.perform(post("/api/v1/reviews"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"));
  }

  @Test
  void documentationAndOtherActuatorEndpointsAreClosedByDefault() throws Exception {
    for (String path :
        new String[] {"/v3/api-docs", "/swagger-ui/index.html", "/actuator/env", "/actuator"}) {
      mvc.perform(get(path))
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"));
    }
  }
}
