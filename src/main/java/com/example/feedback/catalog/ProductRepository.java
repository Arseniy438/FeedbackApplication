package com.example.feedback.catalog;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ProductRepository
    extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {
  @Override
  @EntityGraph(attributePaths = "category")
  Page<Product> findAll(Specification<Product> specification, Pageable pageable);

  @Override
  @EntityGraph(attributePaths = "category")
  Optional<Product> findById(UUID id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from Product p where p.id = :id")
  Optional<Product> findForUpdate(@Param("id") UUID id);

  @Lock(LockModeType.PESSIMISTIC_READ)
  @Query("select p from Product p where p.id = :id")
  Optional<Product> findForReview(@Param("id") UUID id);
}
