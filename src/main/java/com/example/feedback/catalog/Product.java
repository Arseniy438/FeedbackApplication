package com.example.feedback.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "products")
public class Product {
  @Id private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "category_id", nullable = false)
  private Category category;

  @Column(nullable = false, length = 80, unique = true)
  private String sku;

  @Column(nullable = false, length = 200)
  private String name;

  @Column(length = 2000)
  private String description;

  @Column(nullable = false)
  private boolean active;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected Product() {}

  Product(UUID id, Category category, String sku, String name, String description, Instant now) {
    this.id = id;
    this.category = category;
    this.sku = sku;
    this.name = name;
    this.description = description;
    this.active = true;
    this.createdAt = now;
    this.updatedAt = now;
  }

  void update(
      Category category, String sku, String name, String description, boolean active, Instant now) {
    this.category = category;
    this.sku = sku;
    this.name = name;
    this.description = description;
    this.active = active;
    this.updatedAt = now;
  }

  void deactivate(Instant now) {
    if (active) {
      active = false;
      updatedAt = now;
    }
  }

  public UUID getId() {
    return id;
  }

  public Category getCategory() {
    return category;
  }

  public String getSku() {
    return sku;
  }

  public String getName() {
    return name;
  }

  public String getDescription() {
    return description;
  }

  public boolean isActive() {
    return active;
  }

  public boolean isEffectiveActive() {
    return active && category.isActive();
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}
