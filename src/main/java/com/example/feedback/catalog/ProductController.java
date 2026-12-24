package com.example.feedback.catalog;

import com.example.feedback.common.PageResponse;
import com.example.feedback.user.CurrentUser;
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
@RequestMapping("/api/v1/products")
@SecurityRequirement(name = "bearerAuth")
public class ProductController {
  private final CatalogService catalog;

  public ProductController(CatalogService catalog) {
    this.catalog = catalog;
  }

  @GetMapping
  @Parameters({
    @Parameter(
        name = "categoryId",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", format = "uuid")),
    @Parameter(
        name = "active",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "boolean"),
        description =
            "Filters effectiveActive. ADMIN: omitted includes both states; CUSTOMER: active only."),
    @Parameter(
        name = "search",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", maxLength = 200),
        description = "Trimmed literal case-insensitive search in name or SKU."),
    @Parameter(
        name = "page",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "integer", minimum = "0", defaultValue = "0")),
    @Parameter(
        name = "size",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20")),
    @Parameter(
        name = "sort",
        in = ParameterIn.QUERY,
        schema = @Schema(type = "string", defaultValue = "name,asc"),
        description = "One name/createdAt/updatedAt,asc|desc parameter; implicit id tie-breaker.")
  })
  PageResponse<ProductResponse> list(
      @Parameter(hidden = true) @RequestParam MultiValueMap<String, String> parameters,
      @AuthenticationPrincipal CurrentUser user) {
    return catalog.products(CatalogListQuery.parse(parameters, true), user);
  }

  @GetMapping("/{id}")
  ProductResponse get(@PathVariable UUID id, @AuthenticationPrincipal CurrentUser user) {
    return catalog.product(id, user);
  }

  @PostMapping
  ResponseEntity<ProductResponse> create(
      @Valid @RequestBody ProductCreateRequest request, @AuthenticationPrincipal CurrentUser user) {
    ProductResponse response = catalog.createProduct(request, user);
    return ResponseEntity.created(URI.create("/api/v1/products/" + response.id())).body(response);
  }

  @PatchMapping("/{id}")
  ProductResponse patch(
      @PathVariable UUID id,
      @Valid @RequestBody ProductPatchRequest request,
      @AuthenticationPrincipal CurrentUser user) {
    return catalog.patchProduct(id, request, user);
  }

  @DeleteMapping("/{id}")
  ResponseEntity<Void> delete(@PathVariable UUID id, @AuthenticationPrincipal CurrentUser user) {
    catalog.deactivateProduct(id, user);
    return ResponseEntity.noContent().build();
  }
}
