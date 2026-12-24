package com.example.feedback.review;

import com.example.feedback.common.PageResponse;
import com.example.feedback.user.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reviews")
@SecurityRequirement(name = "bearerAuth")
public class ReviewController {
  private final ReviewService reviews;

  public ReviewController(ReviewService reviews) {
    this.reviews = reviews;
  }

  @PostMapping
  ResponseEntity<ReviewResponse> create(
      @Valid @RequestBody ReviewCreateRequest request, @AuthenticationPrincipal CurrentUser user) {
    ReviewResponse response = reviews.create(request, user);
    return ResponseEntity.created(URI.create("/api/v1/reviews/" + response.id())).body(response);
  }

  @GetMapping("/{id}")
  ReviewResponse get(@PathVariable UUID id) {
    return reviews.get(id);
  }

  @GetMapping
  @Operation(
      description =
          "Live reviews. Filter groups combine with AND; title/content search uses OR. Calendar dates are inclusive UTC days.")
  @Parameters({
    @Parameter(
        name = "productId",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", format = "uuid")),
    @Parameter(
        name = "categoryId",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", format = "uuid")),
    @Parameter(
        name = "rating",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "integer", minimum = "1", maximum = "5"),
        description = "Exact rating; cannot combine with ratingFrom/ratingTo."),
    @Parameter(
        name = "ratingFrom",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "integer", minimum = "1", maximum = "5")),
    @Parameter(
        name = "ratingTo",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "integer", minimum = "1", maximum = "5")),
    @Parameter(
        name = "dateFrom",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", format = "date"),
        description = "YYYY-MM-DD, UTC start of this day inclusive."),
    @Parameter(
        name = "dateTo",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", format = "date"),
        description = "YYYY-MM-DD, includes the whole UTC day."),
    @Parameter(
        name = "searchText",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", maxLength = 200),
        description =
            "Trimmed literal case-insensitive substring in title OR content; blank ignored."),
    @Parameter(
        name = "sort",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", defaultValue = "createdAt,desc"),
        description =
            "One createdAt/updatedAt/rating/productName,asc|desc parameter plus same-direction id tie-breaker."),
    @Parameter(
        name = "page",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "integer", minimum = "0", defaultValue = "0")),
    @Parameter(
        name = "size",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
  })
  PageResponse<ReviewResponse> list(
      @Parameter(hidden = true) @RequestParam MultiValueMap<String, String> parameters) {
    return reviews.list(ReviewListQuery.parse(parameters));
  }

  @PatchMapping("/{id}")
  ReviewResponse patch(
      @PathVariable UUID id,
      @Valid @RequestBody ReviewPatchRequest request,
      @AuthenticationPrincipal CurrentUser user) {
    return reviews.patch(id, request, user);
  }

  @DeleteMapping("/{id}")
  ResponseEntity<Void> delete(@PathVariable UUID id, @AuthenticationPrincipal CurrentUser user) {
    reviews.delete(id, user);
    return ResponseEntity.noContent().build();
  }
}
