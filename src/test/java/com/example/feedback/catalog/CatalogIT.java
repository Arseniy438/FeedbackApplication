package com.example.feedback.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.feedback.auth.TokenService;
import com.example.feedback.user.CurrentUser;
import com.example.feedback.user.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "app.demo.seed-enabled=false")
@ActiveProfiles("test")
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CatalogIT {
  @Container @ServiceConnection
  static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12");

  @Autowired TestRestTemplate http;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  @Autowired PasswordEncoder passwords;
  @Autowired UserService users;
  @Autowired TokenService tokens;
  @Autowired CatalogService catalog;
  @Autowired EntityManagerFactory entityManagerFactory;
  private String fixtureHash;
  private String adminToken;
  private String customerToken;
  private CurrentUser admin;

  @BeforeAll
  void configureClientAndFixtures() {
    // JDK transport supports PATCH without adding another HTTP client dependency.
    http.getRestTemplate().setRequestFactory(new JdkClientHttpRequestFactory());
    fixtureHash = passwords.encode("SyntheticCatalog-42!");
  }

  @BeforeEach
  void createIsolatedActors() {
    jdbc.update("delete from products");
    jdbc.update("delete from categories");
    jdbc.update("delete from users");
    CurrentUser original = users.createCustomer("admin@example.test", fixtureHash, "Demo Admin");
    jdbc.update("update users set role = 'ADMIN' where id = ?", original.id());
    admin = users.requireEnabled(original.id());
    adminToken = tokens.issue(admin).accessToken();
    customerToken =
        tokens
            .issue(users.createCustomer("customer@example.test", fixtureHash, "Demo Customer"))
            .accessToken();
  }

  @Test
  void createReadAndPatchUseSafeDtosCanonicalIdentifiersAndLocations() throws Exception {
    JsonNode category = category("Electronics", "  ELECTRONICS  ");
    assertThat(category.size()).isEqualTo(7);
    assertThat(category.get("slug").asText()).isEqualTo("electronics");
    assertThat(category.get("active").asBoolean()).isTrue();
    assertThat(category.get("createdAt").asText()).endsWith("Z");
    assertThat(category.get("updatedAt")).isEqualTo(category.get("createdAt"));
    JsonNode product = product(category, "Phone", " phone-01 ");
    assertThat(product.size()).isEqualTo(10);
    assertThat(product.get("sku").asText()).isEqualTo("PHONE-01");
    assertThat(product.get("categoryName").asText()).isEqualTo("Electronics");
    assertThat(product.get("active").asBoolean()).isTrue();
    assertThat(product.get("effectiveActive").asBoolean()).isTrue();
    String categoryPath = "/categories/" + id(category);
    String productPath = "/products/" + id(product);
    assertThat(body(request(HttpMethod.GET, categoryPath, null, customerToken)))
        .isEqualTo(category);
    assertThat(body(request(HttpMethod.GET, productPath, null, customerToken))).isEqualTo(product);

    JsonNode renamed =
        body(
            request(
                HttpMethod.PATCH,
                categoryPath,
                Map.of("name", "Current category", "slug", " RENAMED "),
                adminToken));
    assertThat(renamed.get("slug").asText()).isEqualTo("renamed");
    assertThat(renamed.get("createdAt")).isEqualTo(category.get("createdAt"));
    assertThat(renamed.get("description").asText()).isEqualTo("Synthetic category");
    JsonNode refreshed = body(request(HttpMethod.GET, productPath, null, customerToken));
    assertThat(refreshed.get("categoryName").asText()).isEqualTo("Current category");
    JsonNode edited =
        body(
            request(
                HttpMethod.PATCH,
                productPath,
                Map.of("sku", " changed-02 ", "name", "Current product"),
                adminToken));
    assertThat(edited.get("sku").asText()).isEqualTo("CHANGED-02");
    assertThat(edited.get("createdAt")).isEqualTo(product.get("createdAt"));
    assertThat(edited.get("description").asText()).isEqualTo("Synthetic product");
    assertThat(
            body(request(HttpMethod.PATCH, categoryPath, "{\"description\":null}", adminToken))
                .get("description")
                .isNull())
        .isTrue();
    assertThat(
            body(request(HttpMethod.PATCH, productPath, "{\"description\":null}", adminToken))
                .get("description")
                .isNull())
        .isTrue();
    assertThat(
            body(request(HttpMethod.GET, productPath, null, customerToken))
                .get("description")
                .isNull())
        .isTrue();
  }

  @Test
  void guestsCannotReadAndCustomersCannotMutateAnyCatalogRoute() throws Exception {
    JsonNode category = category("Name", "slug");
    JsonNode product = product(category, "Name", "SKU");
    for (String path :
        List.of(
            "/categories",
            "/products",
            "/categories/" + id(category),
            "/products/" + id(product))) {
      assertError(request(HttpMethod.GET, path, null, null), 401, "AUTHENTICATION_FAILED");
    }
    for (String resource : List.of("/categories", "/products")) {
      String item = resource + "/" + (resource.equals("/categories") ? id(category) : id(product));
      assertError(
          request(HttpMethod.POST, resource, Map.of(), customerToken), 403, "ACCESS_DENIED");
      assertError(
          request(HttpMethod.PATCH, item, Map.of("name", "Denied"), customerToken),
          403,
          "ACCESS_DENIED");
      assertError(request(HttpMethod.DELETE, item, null, customerToken), 403, "ACCESS_DENIED");
      assertError(request(HttpMethod.POST, resource, Map.of(), null), 401, "AUTHENTICATION_FAILED");
      assertError(request(HttpMethod.PATCH, item, Map.of(), null), 401, "AUTHENTICATION_FAILED");
      assertError(request(HttpMethod.DELETE, item, null, null), 401, "AUTHENTICATION_FAILED");
    }
    assertThat(
            body(request(HttpMethod.GET, "/categories/" + id(category), null, adminToken))
                .get("active")
                .asBoolean())
        .isTrue();
  }

  @Test
  void databaseRoleChangesAndDisablingApplyToCatalogWithExistingTokens() throws Exception {
    jdbc.update("update users set role = 'CUSTOMER' where id = ?", admin.id());
    assertError(
        request(
            HttpMethod.POST, "/categories", Map.of("name", "Denied", "slug", "denied"), adminToken),
        403,
        "ACCESS_DENIED");
    assertThat(
            body(request(HttpMethod.GET, "/categories", null, adminToken)).get("content").isEmpty())
        .isTrue();
    jdbc.update("update users set role = 'ADMIN' where email = 'customer@example.test'");
    assertThat(
            request(
                    HttpMethod.POST,
                    "/categories",
                    Map.of("name", "Allowed", "slug", "allowed"),
                    customerToken)
                .getStatusCode()
                .value())
        .isEqualTo(201);
    jdbc.update("update users set enabled = false where email = 'customer@example.test'");
    assertError(
        request(HttpMethod.GET, "/categories", null, customerToken), 401, "AUTHENTICATION_FAILED");
  }

  @Test
  void inactiveVisibilityUsesEffectiveActivityWithoutRewritingProductFlags() throws Exception {
    JsonNode first = category("First", "first");
    JsonNode second = category("Second", "second");
    JsonNode live = product(first, "Live", "LIVE");
    JsonNode disabled = product(first, "Disabled", "DISABLED");
    JsonNode inherited = product(second, "Inherited", "INHERITED");
    assertNoContent(request(HttpMethod.DELETE, "/products/" + id(disabled), null, adminToken));
    assertNoContent(request(HttpMethod.DELETE, "/categories/" + id(second), null, adminToken));
    JsonNode state = body(request(HttpMethod.GET, "/products/" + id(inherited), null, adminToken));
    assertThat(state.get("active").asBoolean()).isTrue();
    assertThat(state.get("effectiveActive").asBoolean()).isFalse();
    assertThat(
            jdbc.queryForObject(
                "select active from products where id = ?",
                Boolean.class,
                UUID.fromString(id(inherited))))
        .isTrue();
    assertThat(ids(list("/products", Map.of(), adminToken))).hasSize(3);
    assertThat(ids(list("/products", Map.of("active", "true"), adminToken)))
        .containsExactly(id(live));
    assertThat(ids(list("/products", Map.of("active", "false"), adminToken)))
        .containsExactlyInAnyOrder(id(disabled), id(inherited));
    assertThat(ids(list("/products", Map.of(), customerToken))).containsExactly(id(live));
    assertThat(ids(list("/categories", Map.of(), customerToken))).containsExactly(id(first));
    assertThat(ids(list("/categories", Map.of("active", "false"), adminToken)))
        .containsExactly(id(second));
    assertError(
        request(HttpMethod.GET, "/products/" + id(inherited), null, customerToken),
        404,
        "RESOURCE_NOT_FOUND");
    assertError(
        request(HttpMethod.GET, "/products/" + id(disabled), null, customerToken),
        404,
        "RESOURCE_NOT_FOUND");
    assertError(
        request(HttpMethod.GET, "/categories/" + id(second), null, customerToken),
        404,
        "RESOURCE_NOT_FOUND");
    assertError(
        query("/categories", Map.of("active", "false"), customerToken), 403, "ACCESS_DENIED");
    assertError(query("/products", Map.of("active", "false"), customerToken), 403, "ACCESS_DENIED");
    body(
        request(HttpMethod.PATCH, "/categories/" + id(second), Map.of("active", true), adminToken));
    assertThat(ids(list("/products", Map.of(), customerToken)))
        .containsExactlyInAnyOrder(id(live), id(inherited));
    assertThat(
            body(request(HttpMethod.GET, "/products/" + id(disabled), null, adminToken))
                .get("active")
                .asBoolean())
        .isFalse();
  }

  @Test
  void creationAndExplicitReactivationRequireActiveTargetCategory() throws Exception {
    JsonNode category = category("Category", "category");
    JsonNode product = product(category, "Phone", "PHONE");
    assertNoContent(request(HttpMethod.DELETE, "/categories/" + id(category), null, adminToken));
    assertError(
        request(
            HttpMethod.POST,
            "/products",
            Map.of("categoryId", id(category), "sku", "NEW", "name", "Denied"),
            adminToken),
        422,
        "INACTIVE_PRODUCT");
    assertNoContent(request(HttpMethod.DELETE, "/products/" + id(product), null, adminToken));
    assertError(
        request(HttpMethod.PATCH, "/products/" + id(product), Map.of("active", true), adminToken),
        422,
        "INACTIVE_PRODUCT");
    body(
        request(
            HttpMethod.PATCH,
            "/products/" + id(product),
            Map.of("name", "Still editable"),
            adminToken));
    body(
        request(
            HttpMethod.PATCH, "/categories/" + id(category), Map.of("active", true), adminToken));
    JsonNode reactivated =
        body(
            request(
                HttpMethod.PATCH, "/products/" + id(product), Map.of("active", true), adminToken));
    assertThat(reactivated.get("effectiveActive").asBoolean()).isTrue();
  }

  @Test
  void productCanMoveCategoryAndUsesCurrentParentNamesAndFlags() throws Exception {
    JsonNode active = category("Active", "active");
    JsonNode inactive = category("Inactive", "inactive");
    JsonNode product = product(active, "Phone", "PHONE");
    assertNoContent(request(HttpMethod.DELETE, "/categories/" + id(inactive), null, adminToken));
    // Reassignment is not creation or an explicit active=true request.
    JsonNode moved =
        body(
            request(
                HttpMethod.PATCH,
                "/products/" + id(product),
                Map.of("categoryId", id(inactive)),
                adminToken));
    assertThat(moved.get("categoryName").asText()).isEqualTo("Inactive");
    assertThat(moved.get("active").asBoolean()).isTrue();
    assertThat(moved.get("effectiveActive").asBoolean()).isFalse();
    assertError(
        request(HttpMethod.PATCH, "/products/" + id(product), Map.of("active", true), adminToken),
        422,
        "INACTIVE_PRODUCT");
    JsonNode returned =
        body(
            request(
                HttpMethod.PATCH,
                "/products/" + id(product),
                Map.of("categoryId", id(active), "active", true),
                adminToken));
    assertThat(returned.get("categoryId").asText()).isEqualTo(id(active));
    assertThat(returned.get("effectiveActive").asBoolean()).isTrue();
  }

  @Test
  void deleteIsIdempotentAndNeverHardDeletesCatalogData() throws Exception {
    JsonNode category = category("Name", "slug");
    JsonNode product = product(category, "Name", "SKU");
    for (String path : List.of("/categories/" + id(category), "/products/" + id(product))) {
      assertNoContent(request(HttpMethod.DELETE, path, null, adminToken));
      JsonNode first = body(request(HttpMethod.GET, path, null, adminToken));
      assertNoContent(request(HttpMethod.DELETE, path, null, adminToken));
      assertThat(body(request(HttpMethod.GET, path, null, adminToken))).isEqualTo(first);
    }
    assertThat(jdbc.queryForObject("select count(*) from categories", Integer.class)).isEqualTo(1);
    assertThat(jdbc.queryForObject("select count(*) from products", Integer.class)).isEqualTo(1);
  }

  @Test
  void missingIdsAndInvalidUuidUseSafeErrors() throws Exception {
    String absent = UUID.randomUUID().toString();
    for (String resource : List.of("/categories", "/products")) {
      for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.PATCH, HttpMethod.DELETE)) {
        assertError(
            request(
                method,
                resource + "/" + absent,
                method.equals(HttpMethod.PATCH) ? Map.of("name", "Name") : null,
                adminToken),
            404,
            "RESOURCE_NOT_FOUND");
      }
      assertError(
          request(HttpMethod.GET, resource + "/not-a-uuid", null, adminToken),
          400,
          "VALIDATION_ERROR");
    }
    assertError(
        request(
            HttpMethod.POST,
            "/products",
            Map.of("categoryId", absent, "sku", "MISSING", "name", "Name"),
            adminToken),
        404,
        "RESOURCE_NOT_FOUND");
    JsonNode category = category("Name", "slug");
    JsonNode product = product(category, "Name", "SKU");
    assertError(
        request(
            HttpMethod.PATCH, "/products/" + id(product), Map.of("categoryId", absent), adminToken),
        404,
        "RESOURCE_NOT_FOUND");
  }

  @Test
  void duplicatesOnCreateAndPatchAre409AndDoNotMutateExistingRecords() throws Exception {
    JsonNode first = category("First", "first");
    JsonNode second = category("Second", "second");
    assertError(
        request(
            HttpMethod.POST,
            "/categories",
            Map.of("name", "Duplicate", "slug", " FIRST "),
            adminToken),
        409,
        "DUPLICATE_RESOURCE");
    assertError(
        request(HttpMethod.PATCH, "/categories/" + id(second), Map.of("slug", "FIRST"), adminToken),
        409,
        "DUPLICATE_RESOURCE");
    JsonNode one = product(first, "First", "FIRST");
    JsonNode two = product(second, "Second", "SECOND");
    assertError(
        request(
            HttpMethod.POST,
            "/products",
            Map.of("categoryId", id(second), "name", "Duplicate", "sku", " first "),
            adminToken),
        409,
        "DUPLICATE_RESOURCE");
    assertError(
        request(HttpMethod.PATCH, "/products/" + id(two), Map.of("sku", " first "), adminToken),
        409,
        "DUPLICATE_RESOURCE");
    assertThat(
            body(request(HttpMethod.GET, "/categories/" + id(second), null, adminToken))
                .get("slug")
                .asText())
        .isEqualTo("second");
    assertThat(
            body(request(HttpMethod.GET, "/products/" + id(two), null, adminToken))
                .get("sku")
                .asText())
        .isEqualTo("SECOND");
    assertThat(id(one)).isNotEqualTo(id(two));
  }

  @Test
  void concurrentUniqueWritesHaveOneWinnerAndOne409() throws Exception {
    JsonNode category = category("Parent", "parent");
    try (var pool = Executors.newFixedThreadPool(2)) {
      for (String resource : List.of("/categories", "/products")) {
        Object payload =
            resource.equals("/categories")
                ? Map.of("name", "Duplicate", "slug", "duplicate")
                : Map.of("categoryId", id(category), "name", "Duplicate", "sku", "DUPLICATE");
        var first =
            CompletableFuture.supplyAsync(
                () -> request(HttpMethod.POST, resource, payload, adminToken), pool);
        var second =
            CompletableFuture.supplyAsync(
                () -> request(HttpMethod.POST, resource, payload, adminToken), pool);
        var responses = List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        assertThat(responses)
            .extracting(response -> response.getStatusCode().value())
            .containsExactlyInAnyOrder(201, 409);
        assertError(
            responses.stream()
                .filter(response -> response.getStatusCode().value() == 409)
                .findFirst()
                .orElseThrow(),
            409,
            "DUPLICATE_RESOURCE");
      }
    }
  }

  @Test
  void parallelPartialPatchesPreserveIndependentFields() throws Exception {
    JsonNode category = category("Original", "original");
    JsonNode product = product(category, "Original", "ORIGINAL");
    try (var pool = Executors.newFixedThreadPool(2)) {
      for (String path : List.of("/categories/" + id(category), "/products/" + id(product))) {
        var name =
            CompletableFuture.supplyAsync(
                () -> request(HttpMethod.PATCH, path, Map.of("name", "Changed"), adminToken), pool);
        var description =
            CompletableFuture.supplyAsync(
                () ->
                    request(
                        HttpMethod.PATCH,
                        path,
                        Map.of("description", "Changed description"),
                        adminToken),
                pool);
        assertThat(name.get(20, TimeUnit.SECONDS).getStatusCode().value()).isEqualTo(200);
        assertThat(description.get(20, TimeUnit.SECONDS).getStatusCode().value()).isEqualTo(200);
        JsonNode current = body(request(HttpMethod.GET, path, null, adminToken));
        assertThat(current.get("name").asText()).isEqualTo("Changed");
        assertThat(current.get("description").asText()).isEqualTo("Changed description");
      }
    }
  }

  @Test
  void postAndPatchRejectServerFieldsEmptyPatchNullsAndWrongJsonTypes() throws Exception {
    JsonNode category = category("Name", "slug");
    JsonNode product = product(category, "Name", "SKU");
    for (String resource : List.of("/categories", "/products")) {
      String item = resource + "/" + (resource.equals("/categories") ? id(category) : id(product));
      assertError(request(HttpMethod.PATCH, item, Map.of(), adminToken), 400, "VALIDATION_ERROR");
      for (String field :
          List.of(
              "id",
              "createdAt",
              "updatedAt",
              "effectiveActive",
              "categoryName",
              "descriptionPresent",
              "userId")) {
        assertError(
            request(HttpMethod.PATCH, item, Map.of(field, "forbidden"), adminToken),
            400,
            "VALIDATION_ERROR");
        var create =
            new java.util.HashMap<String, Object>(
                resource.equals("/categories")
                    ? Map.of("name", "Name", "slug", "new")
                    : Map.of("categoryId", id(category), "name", "Name", "sku", "NEW"));
        create.put(field, "forbidden");
        assertError(
            request(HttpMethod.POST, resource, create, adminToken), 400, "VALIDATION_ERROR");
      }
      var withActive =
          new java.util.HashMap<String, Object>(
              resource.equals("/categories")
                  ? Map.of("name", "Name", "slug", "new")
                  : Map.of("categoryId", id(category), "name", "Name", "sku", "NEW"));
      withActive.put("active", false);
      assertError(
          request(HttpMethod.POST, resource, withActive, adminToken), 400, "VALIDATION_ERROR");
      for (String patch :
          List.of(
              "{\"name\":null}",
              "{\"active\":null}",
              "{\"name\":123}",
              "{\"active\":\"true\"}",
              "{\"active\":1}",
              "{\"description\":123}",
              "{\"name\":\" \"}")) {
        assertError(request(HttpMethod.PATCH, item, patch, adminToken), 400, "VALIDATION_ERROR");
      }
    }
    for (String patch : List.of("{\"slug\":null}", "{\"slug\":\" \"}")) {
      assertError(
          request(HttpMethod.PATCH, "/categories/" + id(category), patch, adminToken),
          400,
          "VALIDATION_ERROR");
    }
    for (String patch :
        List.of(
            "{\"sku\":null}",
            "{\"sku\":\" \"}",
            "{\"categoryId\":null}",
            "{\"categoryId\":\"bad\"}")) {
      assertError(
          request(HttpMethod.PATCH, "/products/" + id(product), patch, adminToken),
          400,
          "VALIDATION_ERROR");
    }
    assertThat(jdbc.queryForObject("select count(*) from categories", Integer.class)).isEqualTo(1);
    assertThat(jdbc.queryForObject("select count(*) from products", Integer.class)).isEqualTo(1);
  }

  @Test
  void beanValidationRejectsMissingAndOverlongFieldsForCreateAndPatch() throws Exception {
    JsonNode category = category("Name", "slug");
    JsonNode product = product(category, "Name", "SKU");
    for (Map<String, Object> invalid :
        List.<Map<String, Object>>of(
            Map.of("slug", "missing-name"),
            Map.of("name", "missing-slug"),
            Map.of("name", "N".repeat(121), "slug", "long-name"),
            Map.of("name", "Name", "slug", "s".repeat(141)),
            Map.of("name", "Name", "slug", "long-description", "description", "d".repeat(1001)))) {
      assertError(
          request(HttpMethod.POST, "/categories", invalid, adminToken), 400, "VALIDATION_ERROR");
    }
    for (Map<String, Object> invalid :
        List.<Map<String, Object>>of(
            Map.of("sku", "SKU", "name", "missing-category"),
            Map.of("categoryId", id(category), "name", "missing-sku"),
            Map.of("categoryId", id(category), "sku", "NEW", "name", "n".repeat(201)),
            Map.of("categoryId", id(category), "sku", "s".repeat(81), "name", "Name"),
            Map.of(
                "categoryId",
                id(category),
                "sku",
                "NEW",
                "name",
                "Name",
                "description",
                "d".repeat(2001)))) {
      assertError(
          request(HttpMethod.POST, "/products", invalid, adminToken), 400, "VALIDATION_ERROR");
    }
    for (var field : Map.of("name", 121, "slug", 141, "description", 1001).entrySet()) {
      assertError(
          request(
              HttpMethod.PATCH,
              "/categories/" + id(category),
              Map.of(field.getKey(), "x".repeat(field.getValue())),
              adminToken),
          400,
          "VALIDATION_ERROR");
    }
    for (var field : Map.of("name", 201, "sku", 81, "description", 2001).entrySet()) {
      assertError(
          request(
              HttpMethod.PATCH,
              "/products/" + id(product),
              Map.of(field.getKey(), "x".repeat(field.getValue())),
              adminToken),
          400,
          "VALIDATION_ERROR");
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "page=-1",
        "page=no",
        "page=2147483648",
        "size=0",
        "size=-1",
        "size=101",
        "size=",
        "active=1",
        "active=TRUE",
        "active=",
        "sort=sku,asc",
        "sort=id,asc",
        "sort=name,wrong",
        "sort=name",
        "sort=name,",
        "sort=",
        "sort=name,asc,id,asc",
        "sort=name,asc&sort=createdAt,desc",
        "page=0&page=1",
        "unknown=true",
        "searchText=x",
        "sentiment=POSITIVE",
        "categoryId=invalid"
      })
  void invalidQueriesAre400ForBothCatalogLists(String query) throws Exception {
    for (String resource : List.of("/categories", "/products")) {
      assertError(
          request(HttpMethod.GET, resource + "?" + query, null, adminToken), 400, "INVALID_FILTER");
    }
  }

  @Test
  void literalCaseInsensitiveSearchAndFilterGroupsUseAnd() throws Exception {
    JsonNode first = category("Rate 100%_\\Flag", "literal");
    JsonNode second = category("Ordinary", "slug-only-match");
    JsonNode literal = product(first, "Rate 100%_\\Flag", "SKU-LITERAL");
    JsonNode other = product(second, "Ordinary", "SKU-ONLY-MATCH");
    for (String search : List.of("%", "_", "\\", "%_\\", "  fLaG  ")) {
      assertThat(ids(list("/categories", Map.of("search", search), adminToken)))
          .containsExactly(id(first));
      assertThat(ids(list("/products", Map.of("search", search), adminToken)))
          .containsExactly(id(literal));
    }
    assertThat(ids(list("/categories", Map.of("search", "ONLY-MATCH"), adminToken)))
        .containsExactly(id(second));
    assertThat(ids(list("/products", Map.of("search", "sku-only-match"), adminToken)))
        .containsExactly(id(other));
    assertThat(
            ids(
                list(
                    "/products",
                    Map.of("categoryId", id(first), "search", "ordinary"),
                    adminToken)))
        .isEmpty();
    assertThat(
            ids(
                list(
                    "/products",
                    Map.of("categoryId", id(first), "search", "flag", "active", "true"),
                    customerToken)))
        .containsExactly(id(literal));
    assertThat(ids(list("/products", Map.of("search", "' OR 1=1 --"), adminToken))).isEmpty();
    assertThat(ids(list("/products", Map.of("search", "  "), adminToken))).hasSize(2);
    assertError(
        query("/products", Map.of("search", "x".repeat(201)), adminToken), 400, "INVALID_FILTER");
    assertError(
        query("/categories", Map.of("search", "x".repeat(201)), adminToken), 400, "INVALID_FILTER");
    assertError(
        query("/categories", Map.of("categoryId", id(first)), adminToken), 400, "INVALID_FILTER");
  }

  @Test
  void paginationEnvelopeStableTieBreakersAndVeryLargePagesAreCorrect() throws Exception {
    List<String> categoryIds = new ArrayList<>();
    List<String> productIds = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      JsonNode category = category("Same", "slug-" + i);
      categoryIds.add(id(category));
      productIds.add(id(product(category, "Same", "SKU-" + i)));
    }
    jdbc.update(
        "update categories set created_at = '2026-12-24T10:00:00Z', updated_at = '2026-12-24T10:00:00Z'");
    jdbc.update(
        "update products set created_at = '2026-12-24T10:00:00Z', updated_at = '2026-12-24T10:00:00Z'");
    for (String resource : List.of("/categories", "/products")) {
      List<String> sorted =
          (resource.equals("/categories") ? categoryIds : productIds).stream().sorted().toList();
      JsonNode defaults = list(resource, Map.of(), customerToken);
      assertThat(defaults.size()).isEqualTo(7);
      assertThat(defaults.get("page").asInt()).isZero();
      assertThat(defaults.get("size").asInt()).isEqualTo(20);
      assertThat(defaults.get("totalElements").asLong()).isEqualTo(3);
      assertThat(defaults.get("totalPages").asInt()).isEqualTo(1);
      assertThat(defaults.get("first").asBoolean()).isTrue();
      assertThat(defaults.get("last").asBoolean()).isTrue();
      assertThat(ids(defaults)).containsExactlyElementsOf(sorted);
      for (String field : List.of("name", "createdAt", "updatedAt")) {
        assertThat(ids(list(resource, Map.of("sort", field + ",asc"), adminToken)))
            .containsExactlyElementsOf(sorted);
        assertThat(ids(list(resource, Map.of("sort", field + ",DESC"), adminToken)))
            .containsExactlyElementsOf(sorted.reversed());
      }
      JsonNode middle = list(resource, Map.of("page", "1", "size", "1"), customerToken);
      assertThat(ids(middle)).containsExactly(sorted.get(1));
      assertThat(middle.get("totalElements").asLong()).isEqualTo(3);
      assertThat(middle.get("totalPages").asInt()).isEqualTo(3);
      assertThat(middle.get("first").asBoolean()).isFalse();
      assertThat(middle.get("last").asBoolean()).isFalse();
      for (String page : List.of("3", "2147483647")) {
        JsonNode beyond = list(resource, Map.of("page", page, "size", "100"), adminToken);
        assertThat(ids(beyond)).isEmpty();
        assertThat(beyond.get("totalElements").asLong()).isEqualTo(3);
        assertThat(beyond.get("last").asBoolean()).isTrue();
      }
    }
  }

  @Test
  void timestampSortsUseStoredValuesNotNamesOrFormattedDates() throws Exception {
    JsonNode alpha = category("Alpha", "alpha");
    JsonNode zulu = category("Zulu", "zulu");
    JsonNode alphaProduct = product(alpha, "Alpha", "ALPHA");
    JsonNode zuluProduct = product(zulu, "Zulu", "ZULU");
    for (String table : List.of("categories", "products")) {
      jdbc.update(
          "update "
              + table
              + " set created_at = '2026-12-23T10:00:00Z', updated_at = '2026-12-25T10:00:00Z' where name = 'Alpha'");
      jdbc.update(
          "update "
              + table
              + " set created_at = '2026-12-24T10:00:00Z', updated_at = '2026-12-24T10:00:00Z' where name = 'Zulu'");
      String resource = "/" + table;
      String a = table.equals("categories") ? id(alpha) : id(alphaProduct);
      String z = table.equals("categories") ? id(zulu) : id(zuluProduct);
      assertThat(ids(list(resource, Map.of("sort", "createdAt,desc"), adminToken)))
          .containsExactly(z, a);
      assertThat(ids(list(resource, Map.of("sort", "updatedAt,desc"), adminToken)))
          .containsExactly(a, z);
    }
  }

  @Test
  void productListFetchesParentsWithoutNPlusOneWithClosedPersistenceContext() throws Exception {
    for (int i = 0; i < 5; i++) {
      product(category("Category " + i, "cat-" + i), "Product " + i, "SKU-" + i);
    }
    var parameters = new LinkedMultiValueMap<String, String>();
    parameters.add("size", "5");
    var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    statistics.setStatisticsEnabled(true);
    statistics.clear();
    try {
      var page = catalog.products(CatalogListQuery.parse(parameters, true), admin);
      assertThat(page.content()).hasSize(5);
      assertThat(page.content())
          .extracting(ProductResponse::categoryName)
          .containsExactly("Category 0", "Category 1", "Category 2", "Category 3", "Category 4");
      assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    } finally {
      statistics.setStatisticsEnabled(false);
    }
  }

  @Test
  void databaseEnforcesForeignKeysUniquenessCanonicalValuesAndLengths() throws Exception {
    JsonNode category = category("Name", "slug");
    JsonNode product = product(category, "Name", "SKU");
    assertThatThrownBy(() -> jdbc.update("delete from categories"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update products set category_id = ?", UUID.randomUUID()))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update products set sku = 'lowercase'"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update categories set slug = 'UPPERCASE'"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update categories set name = repeat('x', 121)"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update products set description = repeat('x', 2001)"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(jdbc.queryForObject("select category_id from products", UUID.class))
        .isEqualTo(UUID.fromString(id(category)));
    assertThat(
            jdbc.queryForObject(
                "select sku from products where id = ?",
                String.class,
                UUID.fromString(id(product))))
        .isEqualTo("SKU");
  }

  private JsonNode category(String name, String slug) throws Exception {
    var response =
        request(
            HttpMethod.POST,
            "/categories",
            Map.of("name", name, "slug", slug, "description", "Synthetic category"),
            adminToken);
    assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(201);
    JsonNode node = json.readTree(response.getBody());
    assertThat(response.getHeaders().getLocation().toString())
        .isEqualTo("/api/v1/categories/" + id(node));
    return node;
  }

  private JsonNode product(JsonNode category, String name, String sku) throws Exception {
    var response =
        request(
            HttpMethod.POST,
            "/products",
            Map.of(
                "categoryId",
                id(category),
                "name",
                name,
                "sku",
                sku,
                "description",
                "Synthetic product"),
            adminToken);
    assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(201);
    JsonNode node = json.readTree(response.getBody());
    assertThat(response.getHeaders().getLocation().toString())
        .isEqualTo("/api/v1/products/" + id(node));
    return node;
  }

  private ResponseEntity<String> request(
      HttpMethod method, String path, Object payload, String token) {
    return exchange(method, URI.create(http.getRootUri() + "/api/v1" + path), payload, token);
  }

  private ResponseEntity<String> exchange(
      HttpMethod method, URI uri, Object payload, String token) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    if (token != null) {
      headers.setBearerAuth(token);
    }
    return http.exchange(uri, method, new HttpEntity<>(payload, headers), String.class);
  }

  private ResponseEntity<String> query(
      String resource, Map<String, String> parameters, String token) {
    var builder = UriComponentsBuilder.fromUriString(http.getRootUri() + "/api/v1" + resource);
    parameters.forEach((key, value) -> builder.queryParam(key, "{" + key + "}"));
    return exchange(
        HttpMethod.GET, builder.encode().buildAndExpand(parameters).toUri(), null, token);
  }

  private JsonNode list(String resource, Map<String, String> parameters, String token)
      throws Exception {
    return body(query(resource, parameters, token));
  }

  private JsonNode body(ResponseEntity<String> response) throws Exception {
    assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
    return json.readTree(response.getBody());
  }

  private static String id(JsonNode node) {
    return node.get("id").asText();
  }

  private static List<String> ids(JsonNode page) {
    return page.get("content").findValuesAsText("id");
  }

  private void assertNoContent(ResponseEntity<String> response) {
    assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(204);
    assertThat(response.getBody()).isNull();
  }

  private void assertError(ResponseEntity<String> response, int status, String code)
      throws Exception {
    assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(status);
    JsonNode error = json.readTree(response.getBody());
    assertThat(error.get("status").asInt()).isEqualTo(status);
    assertThat(error.get("code").asText()).isEqualTo(code);
    assertThat(error.get("fieldErrors").isObject()).isTrue();
    assertThat(error.get("correlationId").asText())
        .isEqualTo(response.getHeaders().getFirst("X-Correlation-ID"));
    assertThat(response.getBody())
        .doesNotContain(
            "PSQLException",
            "ConstraintViolationException",
            "uq_products",
            "uq_categories",
            "password_hash");
  }
}
