package com.example.feedback.review;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

interface ReviewRepository extends JpaRepository<Review, UUID> {
  @EntityGraph(attributePaths = {"user", "product.category"})
  Optional<Review> findByIdAndDeletedAtIsNull(UUID id);

  @EntityGraph(attributePaths = {"user", "product.category"})
  Page<Review> findAllByDeletedAtIsNull(Pageable pageable);

  long countByDeletedAtIsNull();
}
