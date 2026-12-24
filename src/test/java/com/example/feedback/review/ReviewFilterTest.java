package com.example.feedback.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.feedback.common.ApiProblemException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.LinkedMultiValueMap;

class ReviewFilterTest {
  @ParameterizedTest
  @ValueSource(strings = {"2024-02-29", "2026-03-29", "2026-10-25", "9999-12-31"})
  void inclusiveCalendarDatesAlwaysMapToExactlyOneUtcDay(String date) {
    TimeZone original = TimeZone.getDefault();
    try {
      TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
      ReviewFilter filter = filter(Map.of("dateFrom", date, "dateTo", date));
      assertThat(Duration.between(filter.createdFromInclusive(), filter.createdBeforeExclusive()))
          .isEqualTo(Duration.ofDays(1));
      assertThat(filter.createdFromInclusive()).isEqualTo(Instant.parse(date + "T00:00:00Z"));
      if (date.equals("9999-12-31")) {
        assertThat(filter.createdBeforeExclusive())
            .isEqualTo(Instant.parse("+10000-01-01T00:00:00Z"));
      }
    } finally {
      TimeZone.setDefault(original);
    }
  }

  @Test
  void eitherDateOrRatingBoundCanBeOmitted() {
    assertThat(filter(Map.of("dateFrom", "2026-12-24")).createdBeforeExclusive()).isNull();
    assertThat(filter(Map.of("dateTo", "2026-12-24")).createdFromInclusive()).isNull();
    assertThat(filter(Map.of("ratingFrom", "1")).ratingTo()).isNull();
    assertThat(filter(Map.of("ratingTo", "5")).ratingFrom()).isNull();
    assertThat(filter(Map.of("rating", "3")).rating()).isEqualTo(3);
    assertThat(filter(Map.of("ratingFrom", "3", "ratingTo", "3")).ratingFrom()).isEqualTo(3);
  }

  @Test
  void ratingsRangesAndExactRatingCannotBeCombinedOrReversed() {
    for (Map<String, String> parameters :
        java.util.List.of(
            Map.of("rating", "2", "ratingFrom", "1"),
            Map.of("rating", "2", "ratingTo", "3"),
            Map.of("ratingFrom", "5", "ratingTo", "1"),
            Map.of("dateFrom", "2026-12-25", "dateTo", "2026-12-24"))) {
      assertInvalid(parameters);
    }
    for (String field : java.util.List.of("rating", "ratingFrom", "ratingTo")) {
      for (String value : java.util.List.of("", "0", "6", "-1", "2.0", "NaN", "2147483648")) {
        assertInvalid(Map.of(field, value));
      }
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "2026-02-29",
        "2024-02-30",
        "2026-13-01",
        "2026-01-00",
        "2026-1-01",
        "26-01-01",
        "10000-01-01",
        "-0001-01-01",
        "2026-12-24T00:00:00Z",
        "2026-12-24+04:00",
        " 2026-12-24"
      })
  void nonCalendarDatesAreRejectedForEitherBound(String invalid) {
    assertInvalid(Map.of("dateFrom", invalid));
    assertInvalid(Map.of("dateTo", invalid));
  }

  @Test
  void searchNormalizesWithoutTruncationAndRejectsUnstorableNullCharacters() {
    assertThat(filter(Map.of("searchText", " \t\u2003 ")).searchText()).isNull();
    assertThat(filter(Map.of("searchText", "  Literal%_\\Case  ")).searchText())
        .isEqualTo("Literal%_\\Case");
    assertThat(filter(Map.of("searchText", "  " + "x".repeat(200) + "  ")).searchText())
        .hasSize(200);
    assertInvalid(Map.of("searchText", "x".repeat(201)));
    assertInvalid(Map.of("searchText", "null\u0000byte"));
  }

  @Test
  void uuidAndFilterOnlyFactoryAreStrict() {
    for (String field : java.util.List.of("productId", "categoryId")) {
      for (String value : java.util.List.of("", "not-a-uuid", "1-1-1-1-1")) {
        assertInvalid(Map.of(field, value));
      }
    }
    assertInvalid(Map.of("sort", "createdAt,desc"));
    assertInvalid(Map.of("page", "0"));
    assertThatThrownBy(
            () -> new ReviewFilter(null, null, null, null, null, null, LocalDate.MAX, null))
        .isInstanceOf(ApiProblemException.class);
  }

  @Test
  void everySortFieldMapsOnlyToItsAllowlistedPersistencePath() {
    for (String field : java.util.List.of("createdAt", "updatedAt", "rating", "productName")) {
      String stored = field.equals("productName") ? "product.name" : field;
      assertThat(
              ReviewSort.parse(field + ",DESC").stream()
                  .map(org.springframework.data.domain.Sort.Order::getProperty))
          .containsExactly(stored, "id");
      assertThat(ReviewSort.parse(field + ",asc").getOrderFor("id").getDirection())
          .isEqualTo(org.springframework.data.domain.Sort.Direction.ASC);
    }
    for (String invalid :
        java.util.List.of(
            "",
            "createdAt",
            "id,asc",
            "sentiment,asc",
            "product.name,asc",
            "createdAt,asc,id,asc",
            "rating,wrong",
            "rating,",
            "rating, asc")) {
      assertThatThrownBy(() -> ReviewSort.parse(invalid)).isInstanceOf(ApiProblemException.class);
    }
  }

  private ReviewFilter filter(Map<String, String> values) {
    var parameters = new LinkedMultiValueMap<String, String>();
    values.forEach(parameters::add);
    return ReviewFilter.fromQuery(parameters);
  }

  private void assertInvalid(Map<String, String> values) {
    assertThatThrownBy(() -> filter(values))
        .isInstanceOf(ApiProblemException.class)
        .extracting("code")
        .isEqualTo("INVALID_FILTER");
  }
}
