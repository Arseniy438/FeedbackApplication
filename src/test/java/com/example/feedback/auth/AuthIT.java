package com.example.feedback.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.feedback.user.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AuthIT {
  private static final String PASSWORD = "SyntheticOnly-42!";
  private static final String EMAIL = "demo@example.test";

  @Container @ServiceConnection
  static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12");

  @Autowired TestRestTemplate http;
  @Autowired JdbcTemplate jdbc;
  @Autowired ObjectMapper json;
  @Autowired PasswordEncoder passwords;
  @Autowired JwtDecoder decoder;
  @Autowired JwtEncoder encoder;
  @Autowired DatabaseJwtAuthenticationConverter converter;
  @Autowired UserService users;
  @Autowired Validator validator;
  @Autowired Flyway flyway;

  @BeforeEach
  void cleanIsolatedTestDatabase() {
    jdbc.update("delete from users");
  }

  @Test
  void registrationLoginAndMeReturnSafeDtosAndPersistBcrypt() throws Exception {
    var created = register("  DEMO@EXAMPLE.TEST  ");
    assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(created.getHeaders().getLocation().toString()).isEqualTo("/api/v1/auth/me");
    JsonNode user = json.readTree(created.getBody());
    assertThat(user.get("email").asText()).isEqualTo(EMAIL);
    assertThat(user.get("role").asText()).isEqualTo("CUSTOMER");
    assertThat(user.size()).isEqualTo(5);
    assertThat(user.get("createdAt").asText()).endsWith("Z");
    assertThat(UUID.fromString(user.get("id").asText())).isNotNull();
    String hash = jdbc.queryForObject("select password_hash from users", String.class);
    assertThat(hash).startsWith("$2a$12$");
    assertThat(passwords.matches(PASSWORD, hash)).isTrue();
    assertThat(created.getBody()).doesNotContain(PASSWORD, "passwordHash", "enabled", "updatedAt");

    var login = login(" DEMO@EXAMPLE.TEST ", PASSWORD);
    assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
    JsonNode tokens = json.readTree(login.getBody());
    assertThat(tokens.size()).isEqualTo(3);
    assertThat(tokens.get("tokenType").asText()).isEqualTo("Bearer");
    assertThat(tokens.get("expiresIn").asLong()).isEqualTo(1800);
    String token = tokens.get("accessToken").asText();
    Jwt jwt = decoder.decode(token);
    assertThat(jwt.getSubject()).isEqualTo(user.get("id").asText());
    assertThat(jwt.getExpiresAt()).isEqualTo(jwt.getIssuedAt().plusSeconds(1800));
    var me = me(token);
    assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(json.readTree(me.getBody())).isEqualTo(user);
    assertThat(me.getHeaders().get("Set-Cookie")).isNull();
  }

  @Test
  void duplicateCanonicalEmailMapsConstraintTo409IncludingConcurrentRegistration()
      throws Exception {
    try (var pool = Executors.newFixedThreadPool(2)) {
      var first = CompletableFuture.supplyAsync(() -> register("DEMO@EXAMPLE.TEST"), pool);
      var second = CompletableFuture.supplyAsync(() -> register(" demo@example.test "), pool);
      var responses = List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
      assertThat(responses)
          .extracting(response -> response.getStatusCode().value())
          .containsExactlyInAnyOrder(201, 409);
      var conflict =
          responses.stream()
              .filter(r -> r.getStatusCode().value() == 409)
              .findFirst()
              .orElseThrow();
      assertError(conflict, 409, "DUPLICATE_RESOURCE");
      assertThat(conflict.getBody()).doesNotContain("uq_users_email", "PSQLException", PASSWORD);
      assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isEqualTo(1);
    }
  }

  @Test
  void registrationRejectsAllServerOwnedFieldsAndCreatesNoUser() throws Exception {
    for (String field : List.of("role", "enabled", "id", "passwordHash", "createdAt", "userId")) {
      var body =
          new java.util.HashMap<String, Object>(
              Map.of("email", EMAIL, "password", PASSWORD, "displayName", "Demo"));
      body.put(field, "ADMIN");
      assertError(
          http.postForEntity("/api/v1/auth/register", body, String.class), 400, "VALIDATION_ERROR");
    }
    assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isZero();
  }

  @Test
  void invalidFieldsAndUnicodeByteLimitsAreEnforced() throws Exception {
    for (Map<String, String> body :
        List.of(
            Map.of("email", "invalid", "password", PASSWORD, "displayName", "Demo"),
            Map.of("email", EMAIL, "password", "short", "displayName", "Demo"),
            Map.of("email", EMAIL, "password", "é".repeat(37), "displayName", "Demo"),
            Map.of("email", EMAIL, "password", PASSWORD, "displayName", " "),
            Map.of("email", EMAIL, "password", PASSWORD, "displayName", "x".repeat(151)),
            Map.of("email", EMAIL, "displayName", "Demo"))) {
      var response = http.postForEntity("/api/v1/auth/register", body, String.class);
      assertError(response, 400, "VALIDATION_ERROR");
      assertThat(json.readTree(response.getBody()).get("fieldErrors").size()).isPositive();
    }
    assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isZero();
    var unicode = Map.of("email", EMAIL, "password", "🙂".repeat(18), "displayName", "Demo");
    assertThat(http.postForEntity("/api/v1/auth/register", unicode, String.class).getStatusCode())
        .isEqualTo(HttpStatus.CREATED);
    assertThat(login(EMAIL, "🙂".repeat(18)).getStatusCode()).isEqualTo(HttpStatus.OK);
  }

  @Test
  void wrongUnknownAndDisabledCredentialsHaveIdenticalSafeErrors() throws Exception {
    register(EMAIL);
    var wrong = login(EMAIL, "WrongSynthetic-42!");
    var unknown = login("missing@example.test", PASSWORD);
    jdbc.update("update users set enabled = false");
    var disabled = login(EMAIL, PASSWORD);
    for (var response : List.of(wrong, unknown, disabled)) {
      assertError(response, 401, "AUTHENTICATION_FAILED");
      assertThat(json.readTree(response.getBody()).get("message").asText())
          .isEqualTo("Authentication failed");
      assertThat(response.getBody()).doesNotContain(EMAIL, PASSWORD, "disabled", "passwordHash");
    }
  }

  @Test
  void invalidTokensQueryParametersCookiesAndBasicCannotAuthenticate() throws Exception {
    register(EMAIL);
    String token = token();
    assertError(me("not-a-token"), 401, "AUTHENTICATION_FAILED");
    assertError(
        http.getForEntity("/api/v1/auth/me?access_token=" + token, String.class),
        401,
        "AUTHENTICATION_FAILED");
    HttpHeaders cookies = new HttpHeaders();
    cookies.add("Cookie", "access_token=" + token);
    assertError(
        http.exchange("/api/v1/auth/me", HttpMethod.GET, new HttpEntity<>(cookies), String.class),
        401,
        "AUTHENTICATION_FAILED");
    assertError(
        http.withBasicAuth(EMAIL, PASSWORD).getForEntity("/api/v1/auth/me", String.class),
        401,
        "AUTHENTICATION_FAILED");
    assertError(http.getForEntity("/api/v1/auth/me", String.class), 401, "AUTHENTICATION_FAILED");
  }

  @Test
  void accountDisabledOrDeletedAfterIssuanceImmediatelyRejectsSameToken() throws Exception {
    register(EMAIL);
    String token = token();
    assertThat(me(token).getStatusCode()).isEqualTo(HttpStatus.OK);
    jdbc.update("update users set enabled = false");
    assertError(me(token), 401, "AUTHENTICATION_FAILED");
    jdbc.update("delete from users");
    assertError(me(token), 401, "AUTHENTICATION_FAILED");
  }

  @Test
  void currentDatabaseRoleOverridesStaleClaimsAndFutureRoutesRemainClosed() throws Exception {
    register(EMAIL);
    String token = token();
    jdbc.update("update users set role = 'ADMIN'");
    assertThat(json.readTree(me(token).getBody()).get("role").asText()).isEqualTo("ADMIN");
    var jwt = decoder.decode(token);
    var stale =
        Jwt.withTokenValue("test-only")
            .header("alg", "HS256")
            .subject(jwt.getSubject())
            .claim("role", "ADMIN")
            .build();
    jdbc.update("update users set role = 'CUSTOMER'");
    assertThat(json.readTree(me(token).getBody()).get("role").asText()).isEqualTo("CUSTOMER");
    assertThat(converter.convert(stale).getAuthorities())
        .extracting("authority")
        .containsExactly("ROLE_CUSTOMER");
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    assertError(
        http.exchange(
            "/api/v1/reviews/export", HttpMethod.GET, new HttpEntity<>(headers), String.class),
        403,
        "ACCESS_DENIED");
  }

  @Test
  void devAdminProvisioningIsIdempotentAndDoesNotOverwriteExistingAccounts() {
    var environment =
        new MockEnvironment()
            .withProperty("DEMO_ADMIN_EMAIL", "ADMIN@EXAMPLE.TEST")
            .withProperty("DEMO_ADMIN_PASSWORD", PASSWORD);
    var bootstrap = new DemoAdminBootstrap(environment, validator, users, passwords);
    bootstrap.run(new DefaultApplicationArguments());
    String hash = jdbc.queryForObject("select password_hash from users", String.class);
    assertThat(passwords.matches(PASSWORD, hash)).isTrue();
    assertThat(jdbc.queryForObject("select role from users", String.class)).isEqualTo("ADMIN");
    assertThat(login("admin@example.test", PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
    jdbc.update("update users set role = 'CUSTOMER', enabled = false, display_name = 'Edited'");
    environment.setProperty("DEMO_ADMIN_PASSWORD", "DifferentSynthetic-42!");
    bootstrap.run(new DefaultApplicationArguments());
    assertThat(jdbc.queryForObject("select password_hash from users", String.class))
        .isEqualTo(hash);
    assertThat(jdbc.queryForObject("select role from users", String.class)).isEqualTo("CUSTOMER");
    assertThat(jdbc.queryForObject("select enabled from users", Boolean.class)).isFalse();
    assertThat(jdbc.queryForObject("select display_name from users", String.class))
        .isEqualTo("Edited");
    assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isEqualTo(1);
  }

  @Test
  void migrationIsValidAndDefaultConfigurationDoesNotEnableDemoOrSwagger() throws Exception {
    flyway.validate();
    assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("3");
    assertThat(flyway.migrate().migrationsExecuted).isZero();
    assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isZero();
    assertError(http.getForEntity("/v3/api-docs", String.class), 401, "AUTHENTICATION_FAILED");
    assertError(http.getForEntity("/actuator/env", String.class), 401, "AUTHENTICATION_FAILED");
  }

  @Test
  void oversizedApiBodyIsRejectedWithCanonical400() throws Exception {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
    assertError(
        http.postForEntity(
            "/api/v1/auth/register",
            new HttpEntity<>("{\"password\":\"" + "x".repeat(17_000) + "\"}", headers),
            String.class),
        400,
        "VALIDATION_ERROR");
    assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isZero();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "issuer",
        "audience",
        "expired",
        "future",
        "subject",
        "missing-expiry",
        "missing-subject",
        "signature"
      })
  void invalidJwtIsRejectedByRealHttpSecurityChain(String invalid) throws Exception {
    register(EMAIL);
    var now = Instant.now();
    String subject = jdbc.queryForObject("select id from users", UUID.class).toString();
    var claims =
        JwtClaimsSet.builder()
            .issuer("feedback-test")
            .audience(List.of("feedback-test-api"))
            .subject(subject)
            .issuedAt(now.minusSeconds(300))
            .expiresAt(now.plusSeconds(1800));
    switch (invalid) {
      case "issuer" -> claims.issuer("wrong");
      case "audience" -> claims.audience(List.of("wrong"));
      case "expired" -> claims.expiresAt(now.minusSeconds(60));
      case "future" -> claims.notBefore(now.plusSeconds(300));
      case "subject" -> claims.subject("not-a-uuid");
      case "missing-expiry" -> claims.claims(values -> values.remove("exp"));
      case "missing-subject" -> claims.claims(values -> values.remove("sub"));
      default -> {}
    }
    JwtEncoder signer = encoder;
    if ("signature".equals(invalid)) {
      signer =
          new org.springframework.security.oauth2.jwt.NimbusJwtEncoder(
              new com.nimbusds.jose.jwk.source.ImmutableSecret<>(
                  new javax.crypto.spec.SecretKeySpec(new byte[32], "HmacSHA256")));
    }
    String token =
        signer
            .encode(
                JwtEncoderParameters.from(
                    JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
            .getTokenValue();
    assertError(me(token), 401, "AUTHENTICATION_FAILED");
  }

  @Test
  void databaseEnforcesRoleCanonicalEmailAndRequiredFields() {
    register(EMAIL);
    assertThatThrownBy(() -> jdbc.update("update users set role = 'ROOT'"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update users set email = 'UPPER@EXAMPLE.TEST'"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update users set password_hash = null"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(
            jdbc.queryForObject(
                "select data_type from information_schema.columns where table_name='users' and column_name='created_at'",
                String.class))
        .isEqualTo("timestamp with time zone");
  }

  private ResponseEntity<String> register(String email) {
    return http.postForEntity(
        "/api/v1/auth/register",
        Map.of("email", email, "password", PASSWORD, "displayName", "Demo Customer"),
        String.class);
  }

  private ResponseEntity<String> login(String email, String password) {
    return http.postForEntity(
        "/api/v1/auth/login", Map.of("email", email, "password", password), String.class);
  }

  private String token() throws Exception {
    return json.readTree(login(EMAIL, PASSWORD).getBody()).get("accessToken").asText();
  }

  private ResponseEntity<String> me(String token) {
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    return http.exchange(
        "/api/v1/auth/me", HttpMethod.GET, new HttpEntity<>(headers), String.class);
  }

  private void assertError(ResponseEntity<String> response, int status, String code)
      throws Exception {
    assertThat(response.getStatusCode().value()).isEqualTo(status);
    JsonNode body = json.readTree(response.getBody());
    assertThat(body.get("status").asInt()).isEqualTo(status);
    assertThat(body.get("code").asText()).isEqualTo(code);
    assertThat(body.get("correlationId").asText())
        .isEqualTo(response.getHeaders().getFirst("X-Correlation-ID"));
    assertThat(body.get("fieldErrors").isObject()).isTrue();
    assertThat(response.getBody()).doesNotContain("stackTrace", "password_hash", "PSQLException");
  }
}
