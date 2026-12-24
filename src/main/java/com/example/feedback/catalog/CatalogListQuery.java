package com.example.feedback.catalog;

import com.example.feedback.common.ApiProblemException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.util.MultiValueMap;

record CatalogListQuery(Boolean active, UUID categoryId, String search, Pageable pageable) {
  static CatalogListQuery parse(MultiValueMap<String, String> parameters, boolean products) {
    Set<String> allowed =
        products
            ? Set.of("active", "categoryId", "search", "page", "size", "sort")
            : Set.of("active", "search", "page", "size", "sort");
    parameters.forEach(
        (key, values) -> {
          if (!allowed.contains(key) || values.size() != 1 || values.getFirst() == null) {
            throw ApiProblemException.invalidFilter();
          }
        });
    try {
      int page = integer(parameters, "page", 0);
      int size = integer(parameters, "size", 20);
      if (page < 0 || size < 1 || size > 100) {
        throw ApiProblemException.invalidFilter();
      }
      Boolean active = null;
      if (parameters.containsKey("active")) {
        active =
            switch (parameters.getFirst("active")) {
              case "true" -> true;
              case "false" -> false;
              default -> throw ApiProblemException.invalidFilter();
            };
      }
      UUID categoryId = null;
      if (parameters.containsKey("categoryId")) {
        String raw = parameters.getFirst("categoryId");
        categoryId = UUID.fromString(raw);
        if (!categoryId.toString().equalsIgnoreCase(raw)) {
          throw ApiProblemException.invalidFilter();
        }
      }
      String search = parameters.getFirst("search");
      if (search != null) {
        search = search.trim();
        if (search.length() > 200) {
          throw ApiProblemException.invalidFilter();
        }
        if (search.isBlank()) {
          search = null;
        }
      }
      String rawSort = parameters.getFirst("sort");
      String[] sort = (rawSort == null ? "name,asc" : rawSort).split(",", -1);
      if (sort.length != 2
          || !Set.of("name", "createdAt", "updatedAt").contains(sort[0])
          || !Set.of("asc", "desc").contains(sort[1].toLowerCase(Locale.ROOT))) {
        throw ApiProblemException.invalidFilter();
      }
      Sort.Direction direction = Sort.Direction.fromString(sort[1]);
      return new CatalogListQuery(
          active,
          categoryId,
          search,
          PageRequest.of(page, size, Sort.by(direction, sort[0], "id")));
    } catch (IllegalArgumentException exception) {
      throw ApiProblemException.invalidFilter();
    }
  }

  private static int integer(MultiValueMap<String, String> parameters, String key, int fallback) {
    String value = parameters.getFirst(key);
    return value == null ? fallback : Integer.parseInt(value);
  }
}
