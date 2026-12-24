package com.example.feedback.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class ApiExceptionHandlerTest {
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    var mapper =
        JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();
    var errors =
        new ApiErrorWriter(
            mapper, Clock.fixed(Instant.parse("2026-12-24T10:00:00Z"), ZoneOffset.UTC));
    mvc =
        MockMvcBuilders.standaloneSetup(new ProbeController())
            .setControllerAdvice(new ApiExceptionHandler(errors))
            .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
            .addFilters(new CorrelationIdFilter())
            .build();
  }

  @Test
  void validationUsesCanonicalEnvelopeAndFixedClock() throws Exception {
    var result =
        mvc.perform(
                post("/probe").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.timestamp").value("2026-12-24T10:00:00Z"))
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.message").value("Request validation failed"))
            .andExpect(jsonPath("$.path").value("/probe"))
            .andExpect(jsonPath("$.fieldErrors.name").value("must not be blank"))
            .andReturn();
    var id = result.getResponse().getHeader(CorrelationIdFilter.HEADER);
    assertThat(id).matches("[0-9a-f-]{36}");
    assertThat(result.getResponse().getContentAsString()).contains(id);
    assertThat(MDC.get("correlationId")).isNull();
  }

  @Test
  void malformedJsonAndUnknownFieldsDoNotExposeInput() throws Exception {
    for (String body : new String[] {"{secret-input", "{\"name\":\"ok\",\"role\":\"ADMIN\"}"}) {
      var result =
          mvc.perform(post("/probe").contentType(MediaType.APPLICATION_JSON).content(body))
              .andExpect(status().isBadRequest())
              .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
              .andExpect(jsonPath("$.fieldErrors").isEmpty())
              .andReturn();
      assertThat(result.getResponse().getContentAsString())
          .doesNotContain("secret-input", "ADMIN", "UnrecognizedPropertyException");
    }
  }

  @Test
  void unexpectedExceptionIsSanitizedAndInboundCorrelationIdIsNotTrusted() throws Exception {
    var result =
        mvc.perform(get("/probe/failure").header(CorrelationIdFilter.HEADER, "untrusted-input"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
            .andExpect(jsonPath("$.fieldErrors").isEmpty())
            .andReturn();
    assertThat(result.getResponse().getContentAsString())
        .doesNotContain(
            "sensitive-value", "IllegalStateException", "untrusted-input", "stackTrace");
  }

  @Test
  void missingResourceUsesCanonicalEnvelope() throws Exception {
    mvc.perform(get("/missing"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
  }

  @Test
  void bothOptimisticLockExceptionTypesAreSanitized409() throws Exception {
    for (String path : new String[] {"/probe/spring-conflict", "/probe/jpa-conflict"}) {
      var result =
          mvc.perform(get(path))
              .andExpect(status().isConflict())
              .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"))
              .andExpect(jsonPath("$.fieldErrors").isEmpty())
              .andReturn();
      assertThat(result.getResponse().getContentAsString())
          .doesNotContain("sensitive-value", "OptimisticLock", "java.lang");
    }
  }

  @RestController
  static class ProbeController {
    @PostMapping("/probe")
    Payload create(@Valid @RequestBody Payload payload) {
      return payload;
    }

    @GetMapping("/probe/failure")
    void fail() {
      throw new IllegalStateException("sensitive-value");
    }

    @GetMapping("/probe/spring-conflict")
    void springConflict() {
      throw new org.springframework.orm.ObjectOptimisticLockingFailureException(
          String.class, "sensitive-value");
    }

    @GetMapping("/probe/jpa-conflict")
    void jpaConflict() {
      throw new jakarta.persistence.OptimisticLockException("sensitive-value");
    }
  }

  record Payload(@NotBlank String name) {}
}
