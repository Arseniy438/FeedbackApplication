package com.example.feedback.csv;

import com.example.feedback.review.ReviewExportQuery;
import com.example.feedback.user.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@SecurityRequirement(name = "bearerAuth")
public class ReviewExportController {
  private final ReviewExportQuery query;
  private final ReviewCsvWriter csv;

  public ReviewExportController(ReviewExportQuery query, ReviewCsvWriter csv) {
    this.query = query;
    this.csv = csv;
  }

  @GetMapping("/api/v1/reviews/export")
  @Operation(
      summary = "Export reviews as CSV (ADMIN)",
      description =
          "Same filters/sort as GET /reviews, no page/size. Maximum 5000 rows; excess returns 422 before CSV headers. UTF-8 without BOM, RFC 4180, formula-safe text.")
  @ApiResponse(
      responseCode = "200",
      description = "CSV attachment, including header for zero matches",
      content = @Content(mediaType = "text/csv", schema = @Schema(type = "string")))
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
        schema = @Schema(type = "integer", minimum = "1", maximum = "5")),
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
        schema = @Schema(type = "string", format = "date")),
    @Parameter(
        name = "dateTo",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", format = "date")),
    @Parameter(
        name = "searchText",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", maxLength = 200)),
    @Parameter(
        name = "sort",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", defaultValue = "createdAt,desc"))
  })
  public void export(
      @Parameter(hidden = true) @RequestParam MultiValueMap<String, String> parameters,
      @AuthenticationPrincipal CurrentUser user,
      HttpServletResponse response)
      throws IOException {
    var request = ReviewExportParameters.parse(parameters);
    var rows = query.fetch(request.filter(), request.sort(), user);
    response.setContentType("text/csv");
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.setHeader("Content-Disposition", "attachment; filename=\"reviews.csv\"");
    response.setHeader("Cache-Control", "no-store");
    csv.write(rows, response.getWriter());
  }
}
