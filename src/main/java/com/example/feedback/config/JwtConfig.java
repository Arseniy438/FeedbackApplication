package com.example.feedback.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration(proxyBeanMethods = false)
public class JwtConfig {
  public record TokenSettings(String issuer, String audience) {}

  @Bean
  TokenSettings tokenSettings(Environment environment) {
    String issuer = environment.getRequiredProperty("app.jwt.issuer");
    String audience = environment.getRequiredProperty("app.jwt.audience");
    if (issuer.isBlank() || audience.isBlank()) {
      throw new IllegalStateException("JWT_ISSUER and JWT_AUDIENCE must not be blank");
    }
    return new TokenSettings(issuer, audience);
  }

  @Bean
  SecretKey jwtSecretKey(Environment environment) {
    return decodeSecret(environment.getRequiredProperty("app.jwt.secret"));
  }

  static SecretKey decodeSecret(String encoded) {
    byte[] bytes;
    try {
      bytes = Base64.getDecoder().decode(encoded);
    } catch (IllegalArgumentException exception) {
      throw new IllegalStateException("JWT_SECRET must be valid Base64");
    }
    if (bytes.length < 32) {
      throw new IllegalStateException("JWT_SECRET must contain at least 32 random bytes");
    }
    return new SecretKeySpec(bytes, "HmacSHA256");
  }

  @Bean
  JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
    return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
  }

  @Bean
  JwtDecoder jwtDecoder(SecretKey jwtSecretKey, TokenSettings settings, Clock clock) {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(jwtSecretKey).macAlgorithm(MacAlgorithm.HS256).build();
    JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
    timestamps.setClock(clock);
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            timestamps,
            new JwtIssuerValidator(settings.issuer()),
            jwt -> validateRequiredClaims(jwt, settings)));
    return decoder;
  }

  private static OAuth2TokenValidatorResult validateRequiredClaims(
      Jwt jwt, TokenSettings settings) {
    boolean validSubject = false;
    try {
      validSubject =
          jwt.getSubject() != null
              && UUID.fromString(jwt.getSubject()).toString().equalsIgnoreCase(jwt.getSubject());
    } catch (IllegalArgumentException exception) {
      // Invalid UUID subjects are authentication failures, never server errors.
    }
    if (!validSubject
        || jwt.getExpiresAt() == null
        || jwt.getAudience() == null
        || !jwt.getAudience().contains(settings.audience())) {
      return OAuth2TokenValidatorResult.failure(
          new OAuth2Error("invalid_token", "Invalid token claims", null));
    }
    return OAuth2TokenValidatorResult.success();
  }

  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder(12);
  }
}
