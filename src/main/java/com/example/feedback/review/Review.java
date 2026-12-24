package com.example.feedback.review;

import com.example.feedback.catalog.Product;
import com.example.feedback.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "reviews")
public class Review {
  @Id private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false, updatable = false)
  private AppUser user;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "product_id", nullable = false, updatable = false)
  private Product product;

  @Column(nullable = false)
  private short rating;

  @Column(length = 200)
  private String title;

  @Column(nullable = false, columnDefinition = "text")
  private String content;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Column(name = "deleted_at")
  private Instant deletedAt;

  @Version
  @Column(nullable = false)
  private Long version;

  protected Review() {}

  Review(
      UUID id,
      AppUser user,
      Product product,
      int rating,
      String title,
      String content,
      Instant now) {
    this.id = id;
    this.user = user;
    this.product = product;
    this.rating = (short) rating;
    this.title = title;
    this.content = content;
    this.createdAt = now;
    this.updatedAt = now;
  }

  void update(int rating, String title, String content, Instant now) {
    this.rating = (short) rating;
    this.title = title;
    this.content = content;
    this.updatedAt = now;
  }

  void softDelete(Instant now) {
    deletedAt = now;
    updatedAt = now;
  }

  public UUID getId() {
    return id;
  }

  public AppUser getUser() {
    return user;
  }

  public Product getProduct() {
    return product;
  }

  public short getRating() {
    return rating;
  }

  public String getTitle() {
    return title;
  }

  public String getContent() {
    return content;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public Instant getDeletedAt() {
    return deletedAt;
  }

  public Long getVersion() {
    return version;
  }

  @Override
  public String toString() {
    return "Review[redacted]";
  }
}
