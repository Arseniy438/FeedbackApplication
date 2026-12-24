package com.example.feedback.auth;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

class PasswordValidatorTest {
  private final PasswordValidator validator = new PasswordValidator();

  @Test
  void limitsAreUnicodeCharactersAndUtf8BytesNotJavaLength() {
    assertThat(validator.isValid("a".repeat(11), null)).isFalse();
    assertThat(validator.isValid("a".repeat(12), null)).isTrue();
    assertThat(validator.isValid("a".repeat(72), null)).isTrue();
    assertThat(validator.isValid("a".repeat(73), null)).isFalse();
    assertThat(validator.isValid("é".repeat(36), null)).isTrue();
    assertThat(validator.isValid("é".repeat(37), null)).isFalse();
    assertThat(validator.isValid("🙂".repeat(11), null)).isFalse();
    assertThat(validator.isValid("🙂".repeat(18), null)).isTrue();
    assertThat(validator.isValid("🙂".repeat(19), null)).isFalse();
  }

  @Test
  void dtoRejectsBlankOrMissingPasswordsAndCanonicalizesEmail() {
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var beans = factory.getValidator();
      for (String password : new String[] {null, "", " ".repeat(12), "short"}) {
        assertThat(beans.validate(new RegisterRequest("demo@example.test", password, "Demo")))
            .isNotEmpty();
      }
      var request = new RegisterRequest("  DEMO@EXAMPLE.TEST  ", "SyntheticOnly-42!", "Demo");
      assertThat(request.email()).isEqualTo("demo@example.test");
      assertThat(beans.validate(request)).isEmpty();
      assertThat(request.toString()).doesNotContain(request.password(), request.email());
      assertThat(new LoginRequest(request.email(), request.password()).toString())
          .doesNotContain(request.password());
      assertThat(new TokenResponse("sensitive-token", "Bearer", 1800).toString())
          .doesNotContain("sensitive-token");
    }
  }
}
