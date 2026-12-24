package com.example.feedback.catalog;

import java.time.Instant;
import java.util.UUID;

public record ProductResponse(
    UUID id,
    UUID categoryId,
    String categoryName,
    String sku,
    String name,
    String description,
    boolean active,
    boolean effectiveActive,
    Instant createdAt,
    Instant updatedAt) {
  static ProductResponse from(Product product) {
    return new ProductResponse(
        product.getId(),
        product.getCategory().getId(),
        product.getCategory().getName(),
        product.getSku(),
        product.getName(),
        product.getDescription(),
        product.isActive(),
        product.isEffectiveActive(),
        product.getCreatedAt(),
        product.getUpdatedAt());
  }
}
