package com.example.feedback.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "categories")
public class Category {
  @Id private UUID id;

  @Column(nullable = false, length = 120)
  private String name;

  @Column(nullable = false, length = 140, unique = true)
  private String slug;

  @Column(length = 1000)
  private String description;

  @Column(nullable = false)
  private boolean active;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected Category() {}

  Category(UUID id, String name, String slug, String description, Instant now) {
    this.id = id;
    this.name = name;
    this.slug = slug;
    this.description = description;
    this.active = true;
    this.createdAt = now;
    this.updatedAt = now;
  }

  void update(String name, String slug, String description, boolean active, Instant now) {
    this.name = name;
    this.slug = slug;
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

  public String getName() {
    return name;
  }

  public String getSlug() {
    return slug;
  }

  public String getDescription() {
    return description;
  }

  public boolean isActive() {
    return active;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}
