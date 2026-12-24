package com.example.feedback.catalog;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public class ProductPatchRequest {
  private UUID categoryId;

  @Pattern(regexp = "(?s).*[^\\p{javaWhitespace}].*", message = "must not be blank")
  @Size(max = 80)
  private String sku;

  @Pattern(regexp = "(?s).*[^\\p{javaWhitespace}].*", message = "must not be blank")
  @Size(max = 200)
  private String name;

  @Size(max = 2000)
  private String description;

  private boolean descriptionPresent;
  private Boolean active;

  @JsonSetter(value = "categoryId", nulls = Nulls.FAIL)
  public void setCategoryId(UUID value) {
    categoryId = value;
  }

  @JsonSetter(value = "sku", nulls = Nulls.FAIL)
  public void setSku(String value) {
    sku = CatalogText.sku(value);
  }

  @JsonSetter(value = "name", nulls = Nulls.FAIL)
  public void setName(String value) {
    name = value;
  }

  @JsonSetter("description")
  public void setDescription(String value) {
    descriptionPresent = true;
    description = value;
  }

  @JsonSetter(value = "active", nulls = Nulls.FAIL)
  public void setActive(Boolean value) {
    active = value;
  }

  public UUID getCategoryId() {
    return categoryId;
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

  public Boolean getActive() {
    return active;
  }

  public boolean hasDescription() {
    return descriptionPresent;
  }

  public boolean empty() {
    return categoryId == null
        && sku == null
        && name == null
        && !descriptionPresent
        && active == null;
  }
}
