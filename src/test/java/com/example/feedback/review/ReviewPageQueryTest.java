package com.example.feedback.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.feedback.common.ApiProblemException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Sort;
import org.springframework.util.LinkedMultiValueMap;

class ReviewPageQueryTest {
  @Test
  void defaultsHaveStableNewestFirstOrder() {
    var query = ReviewPageQuery.parse(new LinkedMultiValueMap<>());
    assertThat(query.pageable().getPageNumber()).isZero();
    assertThat(query.pageable().getPageSize()).isEqualTo(20);
    assertThat(query.pageable().getSort())
        .isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt", "id"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "sort",
        "productId",
        "categoryId",
        "rating",
        "searchText",
        "dateFrom",
        "sentiment"
      })
  void futureFiltersAreNotSilentlyIgnoredDuringM4(String name) {
    var parameters = new LinkedMultiValueMap<String, String>();
    parameters.add(name, "value");
    assertThatThrownBy(() -> ReviewPageQuery.parse(parameters))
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
      assertThatThrownBy(() -> ReviewPageQuery.parse(parameters))
          .isInstanceOf(ApiProblemException.class);
    }
    var duplicate = new LinkedMultiValueMap<String, String>();
    duplicate.add("size", "10");
    duplicate.add("size", "20");
    assertThatThrownBy(() -> ReviewPageQuery.parse(duplicate))
        .isInstanceOf(ApiProblemException.class);
  }
}
