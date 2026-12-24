package com.example.feedback.review;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Sort;

public final class ReviewSort {
  private static final Map<String, String> FIELDS =
      Map.of(
          "createdAt",
          "createdAt",
          "updatedAt",
          "updatedAt",
          "rating",
          "rating",
          "productName",
          "product.name");

  private ReviewSort() {}

  public static Sort parse(String value) {
    String[] parts = (value == null ? "createdAt,desc" : value).split(",", -1);
    if (parts.length != 2
        || !FIELDS.containsKey(parts[0])
        || !Set.of("asc", "desc").contains(parts[1].toLowerCase(Locale.ROOT))) {
      throw ReviewFilter.invalid();
    }
    Sort.Direction direction = Sort.Direction.fromString(parts[1]);
    return Sort.by(direction, FIELDS.get(parts[0]), "id");
  }
}
