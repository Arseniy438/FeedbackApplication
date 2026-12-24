package com.example.feedback.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.feedback.auth.TokenService;
import com.example.feedback.user.CurrentUser;
import com.example.feedback.user.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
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
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "app.demo.seed-enabled=false")
@ActiveProfiles("test")
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReviewIT {
  @Container @ServiceConnection
  static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12");

  @Autowired TestRestTemplate http;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  @Autowired PasswordEncoder passwords;
  @Autowired UserService users;
  @Autowired TokenService tokens;
  @Autowired ReviewService service;
  @Autowired ReviewRepository reviews;
  @Autowired PlatformTransactionManager transactionManager;
  @Autowired EntityManagerFactory entityManagerFactory;
  private String fixtureHash;
  private CurrentUser owner;
  private CurrentUser other;
  private CurrentUser admin;
  private String ownerToken;
  private String otherToken;
  private String adminToken;
  private JsonNode category;
  private JsonNode product;

  @BeforeAll
  void clientAndFixtureHash() {
    http.getRestTemplate().setRequestFactory(new JdkClientHttpRequestFactory());
    fixtureHash = passwords.encode("SyntheticReview-42!");
  }

  @BeforeEach
  void fixtures() throws Exception {
    jdbc.update("delete from reviews");
    jdbc.update("delete from products");
    jdbc.update("delete from categories");
    jdbc.update("delete from users");
    owner = users.createCustomer("owner@example.test", fixtureHash, "Review Owner");
    other = users.createCustomer("other@example.test", fixtureHash, "Other Customer");
    CurrentUser initial = users.createCustomer("admin@example.test", fixtureHash, "Administrator");
    jdbc.update("update users set role = 'ADMIN' where id = ?", initial.id());
    admin = users.requireEnabled(initial.id());
    ownerToken = tokens.issue(owner).accessToken();
    otherToken = tokens.issue(other).accessToken();
    adminToken = tokens.issue(admin).accessToken();
    category =
        created(
            request(
                HttpMethod.POST,
                "/categories",
                Map.of("name", "Category", "slug", "category"),
                adminToken));
    product =
        created(
            request(
                HttpMethod.POST,
                "/products",
                Map.of("categoryId", id(category), "sku", "PRODUCT", "name", "Product"),
                adminToken));
  }

  @Test
  void createAndReadReturnOnlySafeContractFieldsAndPreserveOriginalText() throws Exception {
    String raw = "  Original\n\"quoted\" text — 🙂 <data>  ";
    var response =
        request(
            HttpMethod.POST,
            "/reviews",
            Map.of(
                "productId", id(product), "rating", 2, "title", "Original title", "content", raw),
            ownerToken);
    JsonNode review = created(response);
    assertThat(response.getHeaders().getLocation().toString())
        .isEqualTo("/api/v1/reviews/" + id(review));
    assertThat(review.size()).isEqualTo(11);
    assertThat(review.get("authorName").asText()).isEqualTo("Review Owner");
    assertThat(review.get("content").asText()).isEqualTo(raw);
    assertThat(review.get("productName").asText()).isEqualTo("Product");
    assertThat(review.get("categoryId").asText()).isEqualTo(id(category));
    assertThat(review.get("createdAt").asText()).endsWith("Z");
    assertThat(review.get("updatedAt")).isEqualTo(review.get("createdAt"));
    assertThat(response.getBody())
        .doesNotContain(
            "userId", "password", "email", "version", "deletedAt", "sentiment", "analysisStatus");
    assertThat(ok(request(HttpMethod.GET, "/reviews/" + id(review), null, otherToken)))
        .isEqualTo(review);
    assertThat(jdbc.queryForObject("select user_id from reviews", UUID.class))
        .isEqualTo(owner.id());
    assertThat(jdbc.queryForObject("select content from reviews", String.class)).isEqualTo(raw);
    assertThat(jdbc.queryForObject("select version from reviews", Long.class)).isZero();
  }

  @Test
  void adminCreatesAsSelfAndCanModerateWithoutChangingIdentity() throws Exception {
    JsonNode own = createReview(adminToken, id(product), "Admin review");
    JsonNode customer = createReview(ownerToken, id(product), "Customer review");
    assertThat(own.get("authorName").asText()).isEqualTo("Administrator");
    JsonNode changed =
        ok(
            request(
                HttpMethod.PATCH,
                "/reviews/" + id(customer),
                Map.of("content", "Explicitly moderated", "rating", 4),
                adminToken));
    assertThat(changed.get("authorName").asText()).isEqualTo("Review Owner");
    assertThat(changed.get("productId")).isEqualTo(customer.get("productId"));
    assertThat(changed.get("createdAt")).isEqualTo(customer.get("createdAt"));
    assertThat(
            jdbc.queryForObject(
                "select user_id from reviews where id = ?", UUID.class, uuid(customer)))
        .isEqualTo(owner.id());
    assertNoContent(request(HttpMethod.DELETE, "/reviews/" + id(customer), null, adminToken));
    assertError(
        request(HttpMethod.GET, "/reviews/" + id(customer), null, ownerToken),
        404,
        "RESOURCE_NOT_FOUND");
    assertThat(
            ok(request(HttpMethod.GET, "/reviews/" + id(own), null, ownerToken))
                .get("authorName")
                .asText())
        .isEqualTo("Administrator");
  }

  @Test
  void onlyOwnerOrAdminCanMutateAndGuestsCannotAccess() throws Exception {
    JsonNode review = createReview(ownerToken, id(product), "Original");
    String path = "/reviews/" + id(review);
    assertError(
        request(HttpMethod.PATCH, path, Map.of("content", "Forbidden"), otherToken),
        403,
        "ACCESS_DENIED");
    assertError(request(HttpMethod.DELETE, path, null, otherToken), 403, "ACCESS_DENIED");
    assertThat(ok(request(HttpMethod.GET, path, null, otherToken))).isEqualTo(review);
    for (String uri : List.of("/reviews", path)) {
      assertError(request(HttpMethod.GET, uri, null, null), 401, "AUTHENTICATION_FAILED");
    }
    assertError(
        request(
            HttpMethod.POST,
            "/reviews",
            Map.of("productId", id(product), "rating", 3, "content", "Unauthorized"),
            null),
        401,
        "AUTHENTICATION_FAILED");
    assertError(
        request(HttpMethod.PATCH, path, Map.of("rating", 5), null), 401, "AUTHENTICATION_FAILED");
    assertError(request(HttpMethod.DELETE, path, null, null), 401, "AUTHENTICATION_FAILED");
    assertThat(jdbc.queryForObject("select version from reviews", Long.class)).isZero();
  }

  @Test
  void nullableTitleOmissionAndPartialUpdatesAreCorrect() throws Exception {
    JsonNode review =
        created(
            request(
                HttpMethod.POST,
                "/reviews",
                Map.of(
                    "productId",
                    id(product),
                    "rating",
                    1,
                    "content",
                    "Original",
                    "title",
                    "Keep me"),
                ownerToken));
    String path = "/reviews/" + id(review);
    JsonNode rated = ok(request(HttpMethod.PATCH, path, Map.of("rating", 5), ownerToken));
    assertThat(rated.get("title").asText()).isEqualTo("Keep me");
    assertThat(rated.get("content").asText()).isEqualTo("Original");
    assertThat(rated.get("createdAt")).isEqualTo(review.get("createdAt"));
    assertThat(jdbc.queryForObject("select version from reviews", Long.class)).isEqualTo(1);
    JsonNode cleared = ok(request(HttpMethod.PATCH, path, "{\"title\":null}", ownerToken));
    assertThat(cleared.get("title").isNull()).isTrue();
    String text = "  New\ntext  ";
    JsonNode edited = ok(request(HttpMethod.PATCH, path, Map.of("content", text), ownerToken));
    assertThat(edited.get("title").isNull()).isTrue();
    assertThat(edited.get("content").asText()).isEqualTo(text);
    assertThat(edited.get("rating").asInt()).isEqualTo(5);
    assertThat(jdbc.queryForObject("select version from reviews", Long.class)).isEqualTo(3);
    assertError(request(HttpMethod.PATCH, path, Map.of(), ownerToken), 400, "VALIDATION_ERROR");
  }

  @Test
  void softDeletionHidesAllReadsIsNotIdempotentAndAllowsRecreation() throws Exception {
    JsonNode original = createReview(ownerToken, id(product), "Original");
    assertNoContent(request(HttpMethod.DELETE, "/reviews/" + id(original), null, ownerToken));
    for (String token : List.of(ownerToken, otherToken, adminToken)) {
      assertError(
          request(HttpMethod.GET, "/reviews/" + id(original), null, token),
          404,
          "RESOURCE_NOT_FOUND");
      assertError(
          request(HttpMethod.PATCH, "/reviews/" + id(original), Map.of("rating", 1), token),
          404,
          "RESOURCE_NOT_FOUND");
      assertError(
          request(HttpMethod.DELETE, "/reviews/" + id(original), null, token),
          404,
          "RESOURCE_NOT_FOUND");
      assertThat(ids(list(token))).isEmpty();
    }
    assertThat(jdbc.queryForObject("select count(*) from reviews", Long.class)).isEqualTo(1);
    assertThat(jdbc.queryForObject("select content from reviews", String.class))
        .isEqualTo("Original");
    assertThat(jdbc.queryForObject("select deleted_at is not null from reviews", Boolean.class))
        .isTrue();
    assertThat(jdbc.queryForObject("select updated_at = deleted_at from reviews", Boolean.class))
        .isTrue();
    assertThat(jdbc.queryForObject("select version from reviews", Long.class)).isEqualTo(1);
    JsonNode replacement = createReview(ownerToken, id(product), "Replacement");
    assertThat(id(replacement)).isNotEqualTo(id(original));
    assertThat(ids(list(ownerToken))).containsExactly(id(replacement));
    assertThat(jdbc.queryForObject("select count(*) from reviews", Long.class)).isEqualTo(2);
  }

  @Test
  void databaseUniquenessAlsoHandlesConcurrentHttpCreates() throws Exception {
    Object payload =
        Map.of("productId", id(product), "rating", 2, "content", "Concurrent synthetic");
    try (var pool = Executors.newFixedThreadPool(2)) {
      var first =
          CompletableFuture.supplyAsync(
              () -> request(HttpMethod.POST, "/reviews", payload, ownerToken), pool);
      var second =
          CompletableFuture.supplyAsync(
              () -> request(HttpMethod.POST, "/reviews", payload, ownerToken), pool);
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
    assertThat(
            jdbc.queryForObject(
                "select count(*) from reviews where deleted_at is null", Long.class))
        .isEqualTo(1);
    assertError(
        request(HttpMethod.POST, "/reviews", payload, ownerToken), 409, "DUPLICATE_RESOURCE");
    createReview(otherToken, id(product), "Other author is allowed");
    assertThat(jdbc.queryForObject("select count(*) from reviews", Long.class)).isEqualTo(2);
  }

  @Test
  void creationRequiresEffectiveActiveProductButExistingReviewsStayReadableAndEditable()
      throws Exception {
    JsonNode review = createReview(ownerToken, id(product), "Existing");
    assertNoContent(request(HttpMethod.DELETE, "/products/" + id(product), null, adminToken));
    assertError(
        request(
            HttpMethod.POST,
            "/reviews",
            Map.of("productId", id(product), "rating", 1, "content", "Denied"),
            otherToken),
        422,
        "INACTIVE_PRODUCT");
    assertThat(ok(request(HttpMethod.GET, "/reviews/" + id(review), null, otherToken)))
        .isEqualTo(review);
    ok(
        request(
            HttpMethod.PATCH,
            "/reviews/" + id(review),
            Map.of("content", "Still editable"),
            ownerToken));
    ok(request(HttpMethod.PATCH, "/products/" + id(product), Map.of("active", true), adminToken));
    assertNoContent(request(HttpMethod.DELETE, "/categories/" + id(category), null, adminToken));
    assertError(
        request(
            HttpMethod.POST,
            "/reviews",
            Map.of("productId", id(product), "rating", 1, "content", "Denied"),
            adminToken),
        422,
        "INACTIVE_PRODUCT");
    assertThat(ids(list(otherToken))).containsExactly(id(review));
    assertError(
        request(HttpMethod.GET, "/products/" + id(product), null, otherToken),
        404,
        "RESOURCE_NOT_FOUND");
    assertThat(
            ok(request(HttpMethod.GET, "/reviews/" + id(review), null, otherToken))
                .get("content")
                .asText())
        .isEqualTo("Still editable");
  }

  @Test
  void responsesUseCurrentCatalogAndAuthorNamesEvenAfterReassignment() throws Exception {
    JsonNode review = createReview(ownerToken, id(product), "History");
    JsonNode target =
        created(
            request(
                HttpMethod.POST,
                "/categories",
                Map.of("name", "Current category", "slug", "current"),
                adminToken));
    ok(
        request(
            HttpMethod.PATCH,
            "/products/" + id(product),
            Map.of("categoryId", id(target), "name", "Current product"),
            adminToken));
    jdbc.update(
        "update users set display_name = 'Current author', enabled = false where id = ?",
        owner.id());
    assertNoContent(request(HttpMethod.DELETE, "/categories/" + id(target), null, adminToken));
    JsonNode current = ok(request(HttpMethod.GET, "/reviews/" + id(review), null, otherToken));
    assertThat(current.get("productName").asText()).isEqualTo("Current product");
    assertThat(current.get("categoryId").asText()).isEqualTo(id(target));
    assertThat(current.get("categoryName").asText()).isEqualTo("Current category");
    assertThat(current.get("authorName").asText()).isEqualTo("Current author");
    assertThat(current.get("createdAt")).isEqualTo(review.get("createdAt"));
    assertThat(list(otherToken).get("content").get(0)).isEqualTo(current);
  }

  @Test
  void roleChangesAndDisabledUsersCannotBypassOwnership() throws Exception {
    JsonNode review = createReview(ownerToken, id(product), "Original");
    jdbc.update("update users set role = 'CUSTOMER' where id = ?", admin.id());
    assertError(
        request(HttpMethod.PATCH, "/reviews/" + id(review), Map.of("rating", 4), adminToken),
        403,
        "ACCESS_DENIED");
    jdbc.update("update users set role = 'ADMIN' where id = ?", other.id());
    ok(request(HttpMethod.PATCH, "/reviews/" + id(review), Map.of("rating", 4), otherToken));
    jdbc.update("update users set enabled = false where id = ?", other.id());
    assertError(
        request(HttpMethod.DELETE, "/reviews/" + id(review), null, otherToken),
        401,
        "AUTHENTICATION_FAILED");
    assertError(
        request(
            HttpMethod.POST,
            "/reviews",
            Map.of("productId", id(product), "rating", 2, "content", "Denied"),
            otherToken),
        401,
        "AUTHENTICATION_FAILED");
  }

  @Test
  void serverOwnedAndFutureFieldsAreRejectedOnCreateAndPatchForAllRoles() throws Exception {
    JsonNode review = createReview(ownerToken, id(product), "Original");
    for (String token : List.of(ownerToken, adminToken)) {
      for (String field :
          List.of(
              "id",
              "userId",
              "authorName",
              "verifiedPurchase",
              "role",
              "version",
              "createdAt",
              "updatedAt",
              "deletedAt",
              "productName",
              "categoryId",
              "categoryName",
              "sentiment",
              "analysisStatus",
              "analyzedAt",
              "titlePresent")) {
        var payload =
            new java.util.HashMap<String, Object>(
                Map.of("productId", id(product), "rating", 2, "content", "Rejected"));
        payload.put(field, "forbidden");
        assertError(request(HttpMethod.POST, "/reviews", payload, token), 400, "VALIDATION_ERROR");
        assertError(
            request(HttpMethod.PATCH, "/reviews/" + id(review), Map.of(field, "forbidden"), token),
            400,
            "VALIDATION_ERROR");
      }
      assertError(
          request(
              HttpMethod.PATCH, "/reviews/" + id(review), Map.of("productId", id(product)), token),
          400,
          "VALIDATION_ERROR");
    }
    assertThat(jdbc.queryForObject("select user_id from reviews", UUID.class))
        .isEqualTo(owner.id());
    assertThat(jdbc.queryForObject("select product_id from reviews", UUID.class))
        .isEqualTo(uuid(product));
    assertThat(jdbc.queryForObject("select version from reviews", Long.class)).isZero();
  }

  @Test
  void validBoundariesAreAcceptedAndInvalidValuesOrCoercionsAre400() throws Exception {
    JsonNode review =
        created(
            request(
                HttpMethod.POST,
                "/reviews",
                Map.of(
                    "productId",
                    id(product),
                    "rating",
                    1,
                    "title",
                    "t".repeat(200),
                    "content",
                    "c".repeat(4000)),
                ownerToken));
    for (Object rating : List.of(0, -1, 6, 3.5, 2.0, "3", true)) {
      assertError(
          request(
              HttpMethod.POST,
              "/reviews",
              Map.of("productId", id(product), "rating", rating, "content", "Text"),
              otherToken),
          400,
          "VALIDATION_ERROR");
      assertError(
          request(HttpMethod.PATCH, "/reviews/" + id(review), Map.of("rating", rating), ownerToken),
          400,
          "VALIDATION_ERROR");
    }
    for (String content : List.of("", " ", "\t\n\u2003", "c".repeat(4001), "null\u0000byte")) {
      assertError(
          request(
              HttpMethod.POST,
              "/reviews",
              Map.of("productId", id(product), "rating", 2, "content", content),
              otherToken),
          400,
          "VALIDATION_ERROR");
      assertError(
          request(
              HttpMethod.PATCH, "/reviews/" + id(review), Map.of("content", content), ownerToken),
          400,
          "VALIDATION_ERROR");
    }
    for (String patch :
        List.of(
            "{\"rating\":null}",
            "{\"content\":null}",
            "{\"content\":123}",
            "{\"title\":123}",
            "{\"title\":\"null\\u0000byte\"}",
            "{\"rating\":2147483648}")) {
      assertError(
          request(HttpMethod.PATCH, "/reviews/" + id(review), patch, ownerToken),
          400,
          "VALIDATION_ERROR");
    }
    assertError(
        request(
            HttpMethod.POST,
            "/reviews",
            Map.of("productId", id(product), "content", "Missing rating"),
            otherToken),
        400,
        "VALIDATION_ERROR");
    assertError(
        request(
            HttpMethod.POST,
            "/reviews",
            Map.of("rating", 2, "content", "Missing product"),
            otherToken),
        400,
        "VALIDATION_ERROR");
    assertError(
        request(
            HttpMethod.POST, "/reviews", Map.of("productId", id(product), "rating", 2), otherToken),
        400,
        "VALIDATION_ERROR");
    assertError(
        request(
            HttpMethod.PATCH,
            "/reviews/" + id(review),
            Map.of("title", "t".repeat(201)),
            ownerToken),
        400,
        "VALIDATION_ERROR");
    JsonNode updated =
        ok(
            request(
                HttpMethod.PATCH,
                "/reviews/" + id(review),
                Map.of("rating", 5, "title", ""),
                ownerToken));
    assertThat(updated.get("rating").asInt()).isEqualTo(5);
    assertThat(updated.get("title").asText()).isEmpty();
  }

  @Test
  void missingResourcesAndInvalidIdsHaveNoInternalDetails() throws Exception {
    String absent = UUID.randomUUID().toString();
    assertError(
        request(
            HttpMethod.POST,
            "/reviews",
            Map.of("productId", absent, "rating", 3, "content", "Missing"),
            ownerToken),
        404,
        "RESOURCE_NOT_FOUND");
    for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.PATCH, HttpMethod.DELETE)) {
      Object payload = method.equals(HttpMethod.PATCH) ? Map.of("rating", 3) : null;
      assertError(
          request(method, "/reviews/" + absent, payload, ownerToken), 404, "RESOURCE_NOT_FOUND");
    }
    assertError(
        request(HttpMethod.GET, "/reviews/invalid", null, ownerToken), 400, "VALIDATION_ERROR");
    assertError(
        request(
            HttpMethod.POST,
            "/reviews",
            Map.of("productId", "invalid", "rating", 3, "content", "Invalid"),
            ownerToken),
        400,
        "VALIDATION_ERROR");
  }

  @Test
  void livePaginationHasStableOrderCountsAndNoDeletedRows() throws Exception {
    JsonNode first = createReview(ownerToken, id(product), "First");
    JsonNode second = createReview(otherToken, id(product), "Second");
    JsonNode deleted = createReview(adminToken, id(product), "Deleted");
    assertNoContent(request(HttpMethod.DELETE, "/reviews/" + id(deleted), null, adminToken));
    jdbc.update("update reviews set created_at = '2026-12-24T10:00:00Z'");
    List<String> sorted =
        List.of(id(first), id(second)).stream()
            .sorted(java.util.Comparator.reverseOrder())
            .toList();
    JsonNode page = list(otherToken);
    assertThat(ids(page)).containsExactlyElementsOf(sorted);
    assertThat(page.size()).isEqualTo(7);
    assertThat(page.get("size").asInt()).isEqualTo(20);
    assertThat(page.get("totalElements").asInt()).isEqualTo(2);
    assertThat(page.get("first").asBoolean()).isTrue();
    assertThat(page.get("last").asBoolean()).isTrue();
    JsonNode last = ok(request(HttpMethod.GET, "/reviews?page=1&size=1", null, ownerToken));
    assertThat(ids(last)).containsExactly(sorted.get(1));
    assertThat(last.get("totalPages").asInt()).isEqualTo(2);
    assertThat(last.get("first").asBoolean()).isFalse();
    assertThat(last.get("last").asBoolean()).isTrue();
    for (String pageNumber : List.of("2", "2147483647")) {
      JsonNode beyond =
          ok(
              request(
                  HttpMethod.GET, "/reviews?page=" + pageNumber + "&size=100", null, ownerToken));
      assertThat(ids(beyond)).isEmpty();
      assertThat(beyond.get("totalElements").asInt()).isEqualTo(2);
      assertThat(beyond.get("last").asBoolean()).isTrue();
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "page=-1",
        "size=0",
        "size=101",
        "page=no",
        "size=",
        "page=0&page=1",
        "size=1&size=2",
        "productId=unimplemented",
        "rating=2",
        "sort=createdAt,asc",
        "searchText=unimplemented",
        "dateFrom=2026-12-01",
        "sentiment=NEGATIVE"
      })
  void invalidOrFutureQueryParametersAreExplicitlyRejectedDuringM4(String query) throws Exception {
    assertError(
        request(HttpMethod.GET, "/reviews?" + query, null, ownerToken), 400, "INVALID_FILTER");
  }

  @Test
  void csvAndPhaseTwoRoutesRemainClosed() throws Exception {
    for (String token : List.of(ownerToken, adminToken)) {
      assertError(request(HttpMethod.GET, "/reviews/export", null, token), 403, "ACCESS_DENIED");
      assertError(
          request(
              HttpMethod.POST,
              "/reviews/" + UUID.randomUUID() + "/sentiment/retry",
              Map.of(),
              token),
          403,
          "ACCESS_DENIED");
    }
  }

  @Test
  void fullPageFetchesAllRelatedNamesWithoutNPlusOne() throws Exception {
    for (int i = 0; i < 5; i++) {
      JsonNode parent =
          created(
              request(
                  HttpMethod.POST,
                  "/categories",
                  Map.of("name", "Category " + i, "slug", "category-" + i),
                  adminToken));
      JsonNode item =
          created(
              request(
                  HttpMethod.POST,
                  "/products",
                  Map.of("categoryId", id(parent), "sku", "SKU-" + i, "name", "Product " + i),
                  adminToken));
      CurrentUser actor =
          users.createCustomer("reader-" + i + "@example.test", fixtureHash, "Author " + i);
      createReview(tokens.issue(actor).accessToken(), id(item), "Synthetic content " + i);
    }
    var parameters = new org.springframework.util.LinkedMultiValueMap<String, String>();
    parameters.add("size", "5");
    var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    statistics.setStatisticsEnabled(true);
    statistics.clear();
    try {
      var page = service.list(ReviewPageQuery.parse(parameters));
      assertThat(page.content()).hasSize(5);
      assertThat(page.content())
          .extracting(ReviewResponse::authorName)
          .containsExactlyInAnyOrder("Author 0", "Author 1", "Author 2", "Author 3", "Author 4");
      assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    } finally {
      statistics.setStatisticsEnabled(false);
    }
  }

  @Test
  void concurrentJpaUpdatesRaiseOptimisticConflictInsteadOfLostUpdate() throws Exception {
    JsonNode review = createReview(ownerToken, id(product), "Original");
    CountDownLatch loaded = new CountDownLatch(2);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var first =
          CompletableFuture.supplyAsync(
              () -> updateConcurrently(uuid(review), loaded, "First change"), pool);
      var second =
          CompletableFuture.supplyAsync(
              () -> updateConcurrently(uuid(review), loaded, "Second change"), pool);
      assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder("saved", "conflict");
    }
    assertThat(jdbc.queryForObject("select version from reviews", Long.class)).isEqualTo(1);
  }

  @Test
  void staleUpdateCannotResurrectAReviewDeletedByHttpRequest() throws Exception {
    JsonNode review = createReview(ownerToken, id(product), "Original");
    CountDownLatch loaded = new CountDownLatch(1);
    CountDownLatch deleted = new CountDownLatch(1);
    try (var pool = Executors.newSingleThreadExecutor()) {
      var stale =
          CompletableFuture.supplyAsync(
              () -> {
                try {
                  new TransactionTemplate(transactionManager)
                      .executeWithoutResult(
                          status -> {
                            Review entity =
                                reviews.findByIdAndDeletedAtIsNull(uuid(review)).orElseThrow();
                            loaded.countDown();
                            await(deleted);
                            entity.update(
                                4, "Stale", "Must not replace deleted content", Instant.now());
                            reviews.flush();
                          });
                  return "saved";
                } catch (OptimisticLockingFailureException exception) {
                  return "conflict";
                }
              },
              pool);
      try {
        assertThat(loaded.await(10, TimeUnit.SECONDS)).isTrue();
        assertNoContent(request(HttpMethod.DELETE, "/reviews/" + id(review), null, ownerToken));
      } finally {
        deleted.countDown();
      }
      assertThat(stale.get(20, TimeUnit.SECONDS)).isEqualTo("conflict");
    }
    assertThat(jdbc.queryForObject("select deleted_at is not null from reviews", Boolean.class))
        .isTrue();
    assertThat(jdbc.queryForObject("select content from reviews", String.class))
        .isEqualTo("Original");
    assertThat(ids(list(adminToken))).isEmpty();
  }

  @Test
  void databaseConstraintsAndHistoryForeignKeysRemainEffectiveAfterSoftDelete() throws Exception {
    JsonNode review = createReview(ownerToken, id(product), "Original");
    assertThatThrownBy(() -> jdbc.update("update reviews set rating = 6"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update reviews set content = ''"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update reviews set content = repeat('x',4001)"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update reviews set title = repeat('x',201)"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update reviews set product_id = ?", UUID.randomUUID()))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update reviews set user_id = ?", UUID.randomUUID()))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertNoContent(request(HttpMethod.DELETE, "/reviews/" + id(review), null, ownerToken));
    assertThatThrownBy(() -> jdbc.update("delete from users where id = ?", owner.id()))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("delete from products where id = ?", uuid(product)))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(
            jdbc.queryForList(
                "select indexname from pg_indexes where tablename = 'reviews'", String.class))
        .contains(
            "uq_reviews_user_product_active",
            "ix_reviews_active_created",
            "ix_reviews_active_product_created");
  }

  private String updateConcurrently(UUID id, CountDownLatch loaded, String text) {
    try {
      new TransactionTemplate(transactionManager)
          .executeWithoutResult(
              status -> {
                Review entity = reviews.findByIdAndDeletedAtIsNull(id).orElseThrow();
                loaded.countDown();
                await(loaded);
                entity.update(3, entity.getTitle(), text, Instant.now());
                reviews.flush();
              });
      return "saved";
    } catch (OptimisticLockingFailureException exception) {
      return "conflict";
    }
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(10, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Test synchronization timeout");
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Test interrupted");
    }
  }

  private JsonNode createReview(String token, String productId, String text) throws Exception {
    return created(
        request(
            HttpMethod.POST,
            "/reviews",
            Map.of("productId", productId, "rating", 2, "content", text),
            token));
  }

  private ResponseEntity<String> request(
      HttpMethod method, String path, Object payload, String token) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    if (token != null) {
      headers.setBearerAuth(token);
    }
    return http.exchange(
        URI.create(http.getRootUri() + "/api/v1" + path),
        method,
        new HttpEntity<>(payload, headers),
        String.class);
  }

  private JsonNode list(String token) throws Exception {
    return ok(request(HttpMethod.GET, "/reviews", null, token));
  }

  private static String id(JsonNode node) {
    return node.get("id").asText();
  }

  private static UUID uuid(JsonNode node) {
    return UUID.fromString(id(node));
  }

  private static List<String> ids(JsonNode page) {
    return page.get("content").findValuesAsText("id");
  }

  private JsonNode created(ResponseEntity<String> response) throws Exception {
    assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(201);
    return json.readTree(response.getBody());
  }

  private JsonNode ok(ResponseEntity<String> response) throws Exception {
    assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
    return json.readTree(response.getBody());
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
            "uq_reviews",
            "ck_reviews",
            "password_hash",
            "ObjectOptimisticLockingFailureException");
  }
}
