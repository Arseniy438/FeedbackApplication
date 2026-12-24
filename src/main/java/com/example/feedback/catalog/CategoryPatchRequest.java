package com.example.feedback.catalog;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class CategoryPatchRequest {
  @Pattern(regexp = "(?s).*[^\\p{javaWhitespace}].*", message = "must not be blank")
  @Size(max = 120)
  private String name;

  @Pattern(regexp = "(?s).*[^\\p{javaWhitespace}].*", message = "must not be blank")
  @Size(max = 140)
  private String slug;

  @Size(max = 1000)
  private String description;

  private boolean descriptionPresent;
  private Boolean active;

  @JsonSetter(value = "name", nulls = Nulls.FAIL)
  public void setName(String value) {
    name = value;
  }

  @JsonSetter(value = "slug", nulls = Nulls.FAIL)
  public void setSlug(String value) {
    slug = CatalogText.slug(value);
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

  public String getName() {
    return name;
  }

  public String getSlug() {
    return slug;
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
    return name == null && slug == null && !descriptionPresent && active == null;
  }
}
