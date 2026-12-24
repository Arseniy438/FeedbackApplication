package com.example.feedback.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.feedback.common.ApiProblemException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Sort;
import org.springframework.util.LinkedMultiValueMap;

class ReviewListQueryTest {
  @Test
  void defaultsHaveStableNewestFirstOrder() {
    var query = ReviewListQuery.parse(new LinkedMultiValueMap<>());
    assertThat(query.pageable().getPageNumber()).isZero();
    assertThat(query.pageable().getPageSize()).isEqualTo(20);
    assertThat(query.pageable().getSort())
        .isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    assertThat(query.filter().searchText()).isNull();
    assertThat(query.filter().createdFromInclusive()).isNull();
    assertThat(query.filter().createdBeforeExclusive()).isNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "sentiment",
        "analysisStatus",
        "userId",
        "authorName",
        "active",
        "search",
        "unknown"
      })
  void unsupportedAndPhaseTwoFiltersAreNeverIgnored(String name) {
    var parameters = new LinkedMultiValueMap<String, String>();
    parameters.add(name, "value");
    assertThatThrownBy(() -> ReviewListQuery.parse(parameters))
        .isInstanceOf(ApiProblemException.class)
        .extracting("code")
        .isEqualTo("INVALID_FILTER");
  }

  @Test
  void duplicatesAndOutOfBoundsAreRejected() {
    for (String[] value :
        new String[][] {
          {"page", "-1"}, {"page", ""}, {"page", "2147483648"},
          {"size", "0"}, {"size", "101"}, {"size", "invalid"}
        }) {
      var parameters = new LinkedMultiValueMap<String, String>();
      parameters.add(value[0], value[1]);
      assertThatThrownBy(() -> ReviewListQuery.parse(parameters))
          .isInstanceOf(ApiProblemException.class);
    }
    var duplicate = new LinkedMultiValueMap<String, String>();
    duplicate.add("size", "10");
    duplicate.add("size", "20");
    assertThatThrownBy(() -> ReviewListQuery.parse(duplicate))
        .isInstanceOf(ApiProblemException.class);
  }

  @Test
  void combinesTypedFiltersAndSeparatesSortAndPagination() {
    String product = UUID.randomUUID().toString().toUpperCase(java.util.Locale.ROOT);
    String category = UUID.randomUUID().toString();
    var parameters = new LinkedMultiValueMap<String, String>();
    Map.of(
            "productId",
            product,
            "categoryId",
            category,
            "ratingFrom",
            "2",
            "ratingTo",
            "4",
            "dateFrom",
            "2024-02-29",
            "dateTo",
            "2024-03-01",
            "searchText",
            " \u2003Literal\u2003 ",
            "sort",
            "productName,AsC",
            "page",
            "2",
            "size",
            "100")
        .forEach(parameters::add);
    var query = ReviewListQuery.parse(parameters);
    assertThat(query.filter().productId()).isEqualTo(UUID.fromString(product));
    assertThat(query.filter().categoryId()).isEqualTo(UUID.fromString(category));
    assertThat(query.filter().ratingFrom()).isEqualTo(2);
    assertThat(query.filter().ratingTo()).isEqualTo(4);
    assertThat(query.filter().searchText()).isEqualTo("Literal");
    assertThat(query.filter().createdFromInclusive())
        .isEqualTo(Instant.parse("2024-02-29T00:00:00Z"));
    assertThat(query.filter().createdBeforeExclusive())
        .isEqualTo(Instant.parse("2024-03-02T00:00:00Z"));
    assertThat(query.pageable().getOffset()).isEqualTo(200);
    assertThat(query.pageable().getSort())
        .isEqualTo(Sort.by(Sort.Direction.ASC, "product.name", "id"));
    assertThat(query.filter().toString()).doesNotContain("Literal", product, category);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "productId",
        "categoryId",
        "rating",
        "ratingFrom",
        "ratingTo",
        "dateFrom",
        "dateTo",
        "searchText",
        "sort",
        "page",
        "size"
      })
  void everyRepeatedParameterIsRejectedEvenWhenBothValuesAreValid(String field) {
    String value =
        switch (field) {
          case "productId", "categoryId" -> UUID.randomUUID().toString();
          case "rating", "ratingFrom", "ratingTo" -> "2";
          case "dateFrom", "dateTo" -> "2026-12-24";
          case "searchText" -> "literal";
          case "sort" -> "createdAt,desc";
          case "page" -> "0";
          default -> "20";
        };
    var parameters = new LinkedMultiValueMap<String, String>();
    parameters.add(field, value);
    parameters.add(field, value);
    assertThatThrownBy(() -> ReviewListQuery.parse(parameters))
        .isInstanceOf(ApiProblemException.class);
  }
}
