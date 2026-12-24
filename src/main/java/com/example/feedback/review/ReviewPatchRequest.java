package com.example.feedback.review;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class ReviewPatchRequest {
  @Min(1)
  @Max(5)
  private Integer rating;

  @Size(max = 200)
  @Pattern(regexp = "[^\\x00]*", message = "must not contain null characters")
  private String title;

  private boolean titlePresent;

  @Pattern(regexp = "(?s).*[^\\p{javaWhitespace}].*", message = "must not be blank")
  @Pattern(regexp = "[^\\x00]*", message = "must not contain null characters")
  @Size(max = 4000)
  private String content;

  @JsonSetter(value = "rating", nulls = Nulls.FAIL)
  public void setRating(Integer rating) {
    this.rating = rating;
  }

  @JsonSetter("title")
  public void setTitle(String title) {
    titlePresent = true;
    this.title = title;
  }

  @JsonSetter(value = "content", nulls = Nulls.FAIL)
  public void setContent(String content) {
    this.content = content;
  }

  public Integer getRating() {
    return rating;
  }

  public String getTitle() {
    return title;
  }

  public String getContent() {
    return content;
  }

  public boolean hasTitle() {
    return titlePresent;
  }

  public boolean empty() {
    return rating == null && !titlePresent && content == null;
  }

  @Override
  public String toString() {
    return "ReviewPatchRequest[redacted]";
  }
}
