package com.example.feedback.catalog;

import java.util.Locale;

final class CatalogText {
  private CatalogText() {}

  static String slug(String value) {
    return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
  }

  static String sku(String value) {
    return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
  }

  static String likePattern(String search) {
    return "%"
        + search
            .toLowerCase(Locale.ROOT)
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        + "%";
  }
}
