package com.example.feedback.catalog;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface CategoryRepository
    extends JpaRepository<Category, UUID>, JpaSpecificationExecutor<Category> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from Category c where c.id = :id")
  Optional<Category> findForUpdate(@Param("id") UUID id);

  @Lock(LockModeType.PESSIMISTIC_READ)
  @Query("select c from Category c where c.id = :id")
  Optional<Category> findForProduct(@Param("id") UUID id);
}
