package com.example.feedback.review;

import java.time.Instant;
import java.util.UUID;

public record ReviewResponse(
    UUID id,
    UUID productId,
    String productName,
    UUID categoryId,
    String categoryName,
    int rating,
    String title,
    String content,
    String authorName,
    Instant createdAt,
    Instant updatedAt) {
  static ReviewResponse from(Review review) {
    var product = review.getProduct();
    return new ReviewResponse(
        review.getId(),
        product.getId(),
        product.getName(),
        product.getCategory().getId(),
        product.getCategory().getName(),
        review.getRating(),
        review.getTitle(),
        review.getContent(),
        review.getUser().getDisplayName(),
        review.getCreatedAt(),
        review.getUpdatedAt());
  }

  @Override
  public String toString() {
    return "ReviewResponse[redacted]";
  }
}
