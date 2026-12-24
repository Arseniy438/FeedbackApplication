package com.example.feedback.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.validation.Validation;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReviewDtoTest {
  private final JsonMapper json =
      JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

  @Test
  void nullableTitleHasPresenceButRequiredFieldsCannotBeNull() throws Exception {
    var omitted = json.readValue("{\"rating\":4}", ReviewPatchRequest.class);
    var clear = json.readValue("{\"title\":null}", ReviewPatchRequest.class);
    assertThat(omitted.hasTitle()).isFalse();
    assertThat(clear.hasTitle()).isTrue();
    assertThat(clear.getTitle()).isNull();
    assertThat(clear.empty()).isFalse();
    assertThat(json.readValue("{}", ReviewPatchRequest.class).empty()).isTrue();
    for (String input :
        new String[] {
          "{\"rating\":null}", "{\"content\":null}", "{\"productId\":\"forbidden\"}",
          "{\"version\":0}", "{\"userId\":\"forbidden\"}", "{\"titlePresent\":true}"
        }) {
      assertThatThrownBy(() -> json.readValue(input, ReviewPatchRequest.class))
          .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
    }
  }

  @Test
  void validationAndRawTextPreservationFollowTheContract() throws Exception {
    String raw = "  Original\n\"quoted\" text — 🙂  ";
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var validator = factory.getValidator();
      var valid = new ReviewCreateRequest(UUID.randomUUID(), 1, "t".repeat(200), raw);
      assertThat(validator.validate(valid)).isEmpty();
      assertThat(valid.content()).isEqualTo(raw);
      assertThat(
              validator.validate(
                  new ReviewCreateRequest(UUID.randomUUID(), 5, null, "x".repeat(4000))))
          .isEmpty();
      assertThat(validator.validate(new ReviewCreateRequest(null, null, null, null))).isNotEmpty();
      for (String content :
          new String[] {"", " ", "\t\n\u2003", "x".repeat(4001), "null\u0000byte"}) {
        assertThat(validator.validate(new ReviewCreateRequest(UUID.randomUUID(), 3, null, content)))
            .isNotEmpty();
      }
      for (int rating : new int[] {-1, 0, 6}) {
        assertThat(
                validator.validate(
                    new ReviewCreateRequest(UUID.randomUUID(), rating, null, "Text")))
            .isNotEmpty();
      }
      var patch = json.readValue("{\"title\":null}", ReviewPatchRequest.class);
      assertThat(validator.validate(patch)).isEmpty();
      patch.setContent("\n ");
      assertThat(validator.validate(patch)).isNotEmpty();
      assertThat(valid.toString()).doesNotContain(raw);
      patch.setContent(raw);
      assertThat(patch.toString()).doesNotContain(raw);
    }
  }
}
