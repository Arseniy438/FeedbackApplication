package com.example.feedback.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record ProductCreateRequest(
    @NotNull UUID categoryId,
    @NotBlank @Size(max = 80) String sku,
    @NotBlank @Size(max = 200) String name,
    @Size(max = 2000) String description) {
  public ProductCreateRequest {
    sku = CatalogText.sku(sku);
  }
}
