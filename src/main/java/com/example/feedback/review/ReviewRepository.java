package com.example.feedback.review;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

interface ReviewRepository extends JpaRepository<Review, UUID>, JpaSpecificationExecutor<Review> {
  @EntityGraph(attributePaths = {"user", "product.category"})
  Optional<Review> findByIdAndDeletedAtIsNull(UUID id);

  @Override
  @EntityGraph(attributePaths = {"user", "product.category"})
  Page<Review> findAll(Specification<Review> specification, Pageable pageable);
}
