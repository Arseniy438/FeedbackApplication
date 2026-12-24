package com.example.feedback.review;

import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class ReviewSpecifications {
  private ReviewSpecifications() {}

  public static Specification<Review> matching(ReviewFilter filter) {
    return (root, query, builder) -> {
      List<Predicate> predicates = new ArrayList<>();
      predicates.add(builder.isNull(root.get("deletedAt")));
      if (filter.productId() != null) {
        predicates.add(builder.equal(root.get("product").get("id"), filter.productId()));
      }
      if (filter.categoryId() != null) {
        predicates.add(
            builder.equal(root.get("product").get("category").get("id"), filter.categoryId()));
      }
      if (filter.rating() != null) {
        predicates.add(builder.equal(root.get("rating"), filter.rating()));
      }
      if (filter.ratingFrom() != null) {
        predicates.add(builder.greaterThanOrEqualTo(root.get("rating"), filter.ratingFrom()));
      }
      if (filter.ratingTo() != null) {
        predicates.add(builder.lessThanOrEqualTo(root.get("rating"), filter.ratingTo()));
      }
      if (filter.createdFromInclusive() != null) {
        predicates.add(
            builder.greaterThanOrEqualTo(root.get("createdAt"), filter.createdFromInclusive()));
      }
      if (filter.createdBeforeExclusive() != null) {
        predicates.add(builder.lessThan(root.get("createdAt"), filter.createdBeforeExclusive()));
      }
      if (filter.searchText() != null) {
        String pattern =
            "%"
                + filter
                    .searchText()
                    .toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\")
                    .replace("%", "\\%")
                    .replace("_", "\\_")
                + "%";
        predicates.add(
            builder.or(
                builder.like(builder.lower(root.get("title")), pattern, '\\'),
                builder.like(builder.lower(root.get("content")), pattern, '\\')));
      }
      return builder.and(predicates.toArray(Predicate[]::new));
    };
  }
}
