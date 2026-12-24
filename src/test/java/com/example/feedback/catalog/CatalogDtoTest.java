package com.example.feedback.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.validation.Validation;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CatalogDtoTest {
  private final JsonMapper mapper =
      JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

  @Test
  void patchDistinguishesOmittedFromExplicitNullableDescription() throws Exception {
    var omitted = mapper.readValue("{\"name\":\"Changed\"}", CategoryPatchRequest.class);
    var clear = mapper.readValue("{\"description\":null}", CategoryPatchRequest.class);
    assertThat(omitted.hasDescription()).isFalse();
    assertThat(clear.hasDescription()).isTrue();
    assertThat(clear.getDescription()).isNull();
    assertThat(clear.empty()).isFalse();
    assertThat(mapper.readValue("{}", CategoryPatchRequest.class).empty()).isTrue();
    assertThat(
            mapper.readValue("{\"description\":null}", ProductPatchRequest.class).hasDescription())
        .isTrue();
  }

  @Test
  void requiredNullsAndInternalPresenceFlagsCannotBeAssigned() {
    for (String field : new String[] {"name", "slug", "active"}) {
      assertThatThrownBy(
              () -> mapper.readValue("{\"" + field + "\":null}", CategoryPatchRequest.class))
          .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
    }
    for (String field : new String[] {"name", "sku", "categoryId", "active"}) {
      assertThatThrownBy(
              () -> mapper.readValue("{\"" + field + "\":null}", ProductPatchRequest.class))
          .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
    }
    assertThatThrownBy(
            () -> mapper.readValue("{\"descriptionPresent\":true}", CategoryPatchRequest.class))
        .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
  }

  @Test
  void lengthsAndBlankFieldsUseBeanValidationWithoutRequiringOmittedPatchFields() throws Exception {
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var validator = factory.getValidator();
      assertThat(
              validator.validate(
                  new CategoryCreateRequest("N".repeat(120), "S".repeat(140), "D".repeat(1000))))
          .isEmpty();
      assertThat(
              validator.validate(
                  new ProductCreateRequest(
                      UUID.randomUUID(), "S".repeat(80), "N".repeat(200), "D".repeat(2000))))
          .isEmpty();
      assertThat(validator.validate(new CategoryCreateRequest("N".repeat(121), "slug", null)))
          .isNotEmpty();
      assertThat(validator.validate(new ProductCreateRequest(null, "SKU", "Name", null)))
          .isNotEmpty();
      var patch = mapper.readValue("{\"description\":null}", ProductPatchRequest.class);
      assertThat(validator.validate(patch)).isEmpty();
      patch.setName("\u2003");
      assertThat(validator.validate(patch)).isNotEmpty();
    }
  }
}
