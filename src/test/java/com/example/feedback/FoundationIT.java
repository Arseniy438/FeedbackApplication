package com.example.feedback;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "dev"})
@Testcontainers
class FoundationIT {
  @Container @ServiceConnection
  static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12");

  @Autowired TestRestTemplate http;
  @Autowired Flyway flyway;
  @Autowired JdbcTemplate jdbc;
  @Autowired ObjectMapper json;

  @Test
  void cleanDatabaseStartsAndCatalogMigrationsCanRunRepeatedly() {
    flyway.validate();
    assertThat(flyway.info().all()).hasSize(3);
    assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("3");
    assertThat(flyway.migrate().migrationsExecuted).isZero();
    assertThat(
            jdbc.queryForList(
                "select tablename from pg_tables where schemaname = 'public'", String.class))
        .containsExactlyInAnyOrder(
            "flyway_schema_history", "users", "categories", "products", "reviews");
    assertThat(jdbc.queryForObject("show timezone", String.class)).isEqualTo("UTC");
  }

  @Test
  void liveHealthIncludesDatabaseWithoutLeakingDetails() {
    var response = http.getForEntity("/actuator/health", String.class);
    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody()).isEqualTo("{\"status\":\"UP\"}");
    assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isNotBlank();
    assertThat(response.getHeaders().get("Set-Cookie")).isNull();
  }

  @Test
  void devOpenApiAndSwaggerAreServedWithoutFutureBusinessEndpoints() throws Exception {
    var docs = http.getForEntity("/v3/api-docs", String.class);
    assertThat(docs.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(docs.getBody())
        .contains("Customer Feedback and Review Analyzer")
        .contains("/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/me", "bearerAuth")
        .contains("/api/v1/categories", "/api/v1/products")
        .contains("/api/v1/reviews")
        .contains("/api/v1/reviews/export")
        .doesNotContain("/api/v1/ai", "analysisStatus", "sentiment");
    var document = json.readTree(docs.getBody());
    assertThat(
            document
                .at("/paths/~1api~1v1~1reviews~1export/get/parameters")
                .findValuesAsText("name"))
        .containsExactlyInAnyOrder(
            "productId",
            "categoryId",
            "rating",
            "ratingFrom",
            "ratingTo",
            "dateFrom",
            "dateTo",
            "searchText",
            "sort");
    assertThat(
            document
                .at("/paths/~1api~1v1~1reviews~1export/get/responses/200/content/text~1csv")
                .isMissingNode())
        .isFalse();
    assertThat(document.at("/paths/~1api~1v1~1categories/get/parameters").findValuesAsText("name"))
        .containsExactlyInAnyOrder("active", "search", "page", "size", "sort");
    assertThat(document.at("/paths/~1api~1v1~1products/get/parameters").findValuesAsText("name"))
        .containsExactlyInAnyOrder("categoryId", "active", "search", "page", "size", "sort");
    var categoryPatch = document.at("/components/schemas/CategoryPatchRequest/properties");
    assertThat(categoryPatch.propertyStream().map(java.util.Map.Entry::getKey).toList())
        .containsExactlyInAnyOrder("name", "slug", "description", "active");
    var productPatch = document.at("/components/schemas/ProductPatchRequest/properties");
    assertThat(productPatch.propertyStream().map(java.util.Map.Entry::getKey).toList())
        .containsExactlyInAnyOrder("categoryId", "sku", "name", "description", "active");
    var reviewPatch = document.at("/components/schemas/ReviewPatchRequest/properties");
    assertThat(reviewPatch.propertyStream().map(java.util.Map.Entry::getKey).toList())
        .containsExactlyInAnyOrder("rating", "title", "content");
    var reviewResponse = document.at("/components/schemas/ReviewResponse/properties");
    assertThat(reviewResponse.propertyStream().map(java.util.Map.Entry::getKey).toList())
        .containsExactlyInAnyOrder(
            "id",
            "productId",
            "productName",
            "categoryId",
            "categoryName",
            "rating",
            "title",
            "content",
            "authorName",
            "createdAt",
            "updatedAt");
    assertThat(document.at("/paths/~1api~1v1~1reviews/get/parameters").findValuesAsText("name"))
        .containsExactlyInAnyOrder(
            "productId",
            "categoryId",
            "rating",
            "ratingFrom",
            "ratingTo",
            "dateFrom",
            "dateTo",
            "searchText",
            "sort",
            "page",
            "size");
    var swagger = http.getForEntity("/swagger-ui/index.html", String.class);
    assertThat(swagger.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(swagger.getBody()).contains("Swagger UI");
  }

  @Test
  void liveSecurityErrorsUseTheSameEnvelope() {
    var response = http.getForEntity("/api/v1/reviews", String.class);
    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(response.getBody())
        .contains("\"code\":\"AUTHENTICATION_FAILED\"", "\"fieldErrors\":{}")
        .doesNotContain("exception", "trace");
    assertThat(response.getBody()).contains(response.getHeaders().getFirst("X-Correlation-ID"));
  }
}
