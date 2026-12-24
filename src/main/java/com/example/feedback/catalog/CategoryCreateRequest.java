package com.example.feedback.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CategoryCreateRequest(
    @NotBlank @Size(max = 120) String name,
    @NotBlank @Size(max = 140) String slug,
    @Size(max = 1000) String description) {
  public CategoryCreateRequest {
    slug = CatalogText.slug(slug);
  }
}
