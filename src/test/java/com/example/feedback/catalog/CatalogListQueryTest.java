package com.example.feedback.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.feedback.common.ApiProblemException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Sort;
import org.springframework.util.LinkedMultiValueMap;

class CatalogListQueryTest {
  @Test
  void defaultsAndDescendingTieBreakerAreExplicit() {
    var parameters = new LinkedMultiValueMap<String, String>();
    var defaults = CatalogListQuery.parse(parameters, false);
    assertThat(defaults.pageable().getPageNumber()).isZero();
    assertThat(defaults.pageable().getPageSize()).isEqualTo(20);
    assertThat(defaults.pageable().getSort()).isEqualTo(Sort.by("name", "id"));
    assertThat(defaults.active()).isNull();
    parameters.add("sort", "createdAt,DeSc");
    parameters.add("search", "  PHONE  ");
    var query = CatalogListQuery.parse(parameters, true);
    assertThat(query.search()).isEqualTo("PHONE");
    assertThat(query.pageable().getSort())
        .isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt", "id"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"page", "size", "active", "search", "sort", "categoryId"})
  void duplicatedParametersAreNeverSilentlyIgnored(String field) {
    var parameters = new LinkedMultiValueMap<String, String>();
    parameters.add(field, "value");
    parameters.add(field, "other");
    assertThatThrownBy(() -> CatalogListQuery.parse(parameters, true))
        .isInstanceOf(ApiProblemException.class)
        .extracting("code")
        .isEqualTo("INVALID_FILTER");
  }

  @Test
  void categoryFilterIsProductOnlyAndSearchEscapesLiteralSpecialCharacters() {
    var parameters = new LinkedMultiValueMap<String, String>();
    parameters.add("categoryId", "10000000-0000-0000-0000-000000000001");
    assertThatThrownBy(() -> CatalogListQuery.parse(parameters, false))
        .isInstanceOf(ApiProblemException.class);
    assertThat(CatalogListQuery.parse(parameters, true).categoryId()).isNotNull();
    assertThat(CatalogText.likePattern("A%_\\B")).isEqualTo("%a\\%\\_\\\\b%");
    assertThat(CatalogText.slug(" TECH ")).isEqualTo("tech");
    assertThat(CatalogText.sku(" phone-01 ")).isEqualTo("PHONE-01");
  }
}
