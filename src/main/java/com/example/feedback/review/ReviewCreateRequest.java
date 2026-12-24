package com.example.feedback.review;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record ReviewCreateRequest(
    @NotNull UUID productId,
    @NotNull @Min(1) @Max(5) Integer rating,
    @Size(max = 200) @Pattern(regexp = "[^\\x00]*", message = "must not contain null characters")
        String title,
    @NotBlank
        @Pattern(regexp = "(?s).*[^\\p{javaWhitespace}].*", message = "must not be blank")
        @Pattern(regexp = "[^\\x00]*", message = "must not contain null characters")
        @Size(max = 4000)
        String content) {
  @Override
  public String toString() {
    return "ReviewCreateRequest[redacted]";
  }
}
