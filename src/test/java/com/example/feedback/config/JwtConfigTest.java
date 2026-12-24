package com.example.feedback.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.feedback.auth.TokenService;
import com.example.feedback.user.CurrentUser;
import com.example.feedback.user.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

class JwtConfigTest {
  private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
  private static final String SUBJECT = UUID.randomUUID().toString();
  private final JwtConfig config = new JwtConfig();
  private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
  private final JwtConfig.TokenSettings settings =
      new JwtConfig.TokenSettings("issuer", "audience");
  private final javax.crypto.SecretKey key =
      JwtConfig.decodeSecret(Base64.getEncoder().encodeToString(new byte[32]));

  @Test
  void issuedTokenUsesHs256UuidSubjectAndExactlyThirtyMinutes() {
    var response =
        new TokenService(config.jwtEncoder(key), settings, clock)
            .issue(
                new CurrentUser(
                    UUID.fromString(SUBJECT), "demo@example.test", "Demo", Role.CUSTOMER, NOW));
    var jwt = config.jwtDecoder(key, settings, clock).decode(response.accessToken());
    assertThat(jwt.getHeaders().get("alg")).isEqualTo("HS256");
    assertThat(jwt.getSubject()).isEqualTo(SUBJECT);
    assertThat(jwt.getClaimAsString("iss")).isEqualTo("issuer");
    assertThat(jwt.getAudience()).containsExactly("audience");
    assertThat(jwt.getIssuedAt()).isEqualTo(NOW);
    assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plusSeconds(1800));
    assertThat(response.tokenType()).isEqualTo("Bearer");
    assertThat(response.expiresIn()).isEqualTo(1800);
    assertThat(jwt.getClaims()).doesNotContainKeys("email", "password", "role");
  }

  static Stream<Consumer<JwtClaimsSet.Builder>> invalidClaims() {
    return Stream.of(
        builder -> builder.issuer("wrong"),
        builder -> builder.audience(List.of("wrong")),
        builder -> builder.claims(claims -> claims.remove("aud")),
        builder -> builder.claims(claims -> claims.remove("iss")),
        builder -> builder.claims(claims -> claims.remove("exp")),
        builder -> builder.claims(claims -> claims.remove("sub")),
        builder -> builder.subject("not-a-uuid"),
        builder -> builder.subject("1-1-1-1-1"),
        builder -> builder.issuedAt(NOW.minusSeconds(120)).expiresAt(NOW.minusSeconds(1)),
        builder -> builder.notBefore(NOW.plusSeconds(60)));
  }

  @ParameterizedTest
  @MethodSource("invalidClaims")
  void decoderRejectsInvalidOrMissingClaims(Consumer<JwtClaimsSet.Builder> change) {
    var claims = validClaims();
    change.accept(claims);
    String token = sign(key, MacAlgorithm.HS256, claims.build());
    assertThatThrownBy(() -> config.jwtDecoder(key, settings, clock).decode(token))
        .isInstanceOf(JwtException.class);
  }

  @Test
  void decoderRejectsWrongSignatureAlgorithmAndMalformedTokens() {
    var otherKey =
        JwtConfig.decodeSecret(
            Base64.getEncoder()
                .encodeToString(
                    "other-key-32-bytes-for-tests-only"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    String wrongSignature = sign(otherKey, MacAlgorithm.HS256, validClaims().build());
    var longKey = new javax.crypto.spec.SecretKeySpec(new byte[64], "HmacSHA512");
    String wrongAlgorithm = sign(longKey, MacAlgorithm.HS512, validClaims().build());
    for (String token : List.of(wrongSignature, wrongAlgorithm, "malformed", "e30.e30.")) {
      assertThatThrownBy(() -> config.jwtDecoder(key, settings, clock).decode(token))
          .isInstanceOf(JwtException.class);
    }
  }

  @Test
  void invalidConfigurationFailsWithoutEchoingSecret() {
    for (String value : List.of("sensitive-invalid-input!", "YWJj")) {
      assertThatThrownBy(() -> JwtConfig.decodeSecret(value))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageNotContaining(value)
          .hasNoCause();
    }
    assertThat(config.passwordEncoder().encode("SyntheticOnly-42!")).startsWith("$2a$12$");
  }

  private JwtClaimsSet.Builder validClaims() {
    return JwtClaimsSet.builder()
        .issuer("issuer")
        .audience(List.of("audience"))
        .subject(SUBJECT)
        .issuedAt(NOW)
        .expiresAt(NOW.plusSeconds(1800));
  }

  private String sign(
      javax.crypto.SecretKey signingKey, MacAlgorithm algorithm, JwtClaimsSet claims) {
    return config
        .jwtEncoder(signingKey)
        .encode(JwtEncoderParameters.from(JwsHeader.with(algorithm).build(), claims))
        .getTokenValue();
  }
}
