package com.example.feedback.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.feedback.auth.TokenService;
import com.example.feedback.user.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import java.net.URI;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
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
class ReviewQueryIT {
  @Container @ServiceConnection
  static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12");

  private static final UUID CATEGORY_A = UUID.fromString("20000000-0000-0000-0000-000000000001");
  private static final UUID CATEGORY_B = UUID.fromString("20000000-0000-0000-0000-000000000002");
  private static final UUID PRODUCT_A = UUID.fromString("30000000-0000-0000-0000-000000000001");
  private static final UUID PRODUCT_B = UUID.fromString("30000000-0000-0000-0000-000000000002");
  private static final UUID PRODUCT_C = UUID.fromString("30000000-0000-0000-0000-000000000003");
  @Autowired TestRestTemplate http;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  @Autowired UserService users;
  @Autowired PasswordEncoder passwords;
  @Autowired TokenService tokens;
  @Autowired ReviewService service;
  @Autowired ReviewExportQuery exportQuery;
  @Autowired ReviewRepository reviews;
  @Autowired EntityManagerFactory entityManagerFactory;
  private String hash;
  private String customerToken;
  private String adminToken;
  private UUID readerId;
  private final List<Row> rows = new ArrayList<>();
  private final Map<UUID, String> names = new HashMap<>();
  private Row before;
  private Row start;
  private Row middle;
  private Row end;
  private Row after;
  private Row deleted;
  private Row otherProduct;
  private Row otherCategory;

  @BeforeAll
  void passwordFixture() {
    hash = passwords.encode("SyntheticQuery-42!");
  }

  @BeforeEach
  void data() {
    jdbc.update("delete from reviews");
    jdbc.update("delete from products");
    jdbc.update("delete from categories");
    jdbc.update("delete from users");
    rows.clear();
    names.clear();
    var reader = users.createCustomer("reader@example.test", hash, "Query Reader");
    readerId = reader.id();
    customerToken = tokens.issue(reader).accessToken();
    var admin = users.createCustomer("admin@example.test", hash, "Query Administrator");
    jdbc.update("update users set role='ADMIN' where id=?", admin.id());
    adminToken = tokens.issue(users.requireEnabled(admin.id())).accessToken();
    for (var entry : Map.of(CATEGORY_A, "Category A", CATEGORY_B, "Category B").entrySet()) {
      jdbc.update(
          "insert into categories(id,name,slug,created_at,updated_at) values (?,?,?,now(),now())",
          entry.getKey(),
          entry.getValue(),
          entry.getValue().toLowerCase(java.util.Locale.ROOT).replace(' ', '-'));
    }
    product(PRODUCT_A, CATEGORY_A, "Zulu");
    product(PRODUCT_B, CATEGORY_A, "Alpha");
    product(PRODUCT_C, CATEGORY_B, "Alpha");
    before =
        row(
            PRODUCT_A,
            2,
            "Battery before",
            "Before boundary",
            "2026-12-23T23:59:59.999999Z",
            "2026-12-26T09:00:00Z",
            false);
    start =
        row(
            PRODUCT_A,
            2,
            "BATTERY title",
            "Start boundary",
            "2026-12-24T00:00:00Z",
            "2026-12-27T12:00:00Z",
            false);
    middle =
        row(
            PRODUCT_A,
            3,
            null,
            "Battery in content",
            "2026-12-24T12:00:00Z",
            "2026-12-25T12:00:00Z",
            false);
    end =
        row(
            PRODUCT_A,
            1,
            "Unrelated title",
            "Battery end",
            "2026-12-24T23:59:59.999999Z",
            "2026-12-28T12:00:00Z",
            false);
    after =
        row(
            PRODUCT_A,
            2,
            "Battery next day",
            "After boundary",
            "2026-12-25T00:00:00Z",
            "2026-12-29T12:00:00Z",
            false);
    deleted =
        row(
            PRODUCT_A,
            2,
            "BATTERY deleted",
            "Deleted content",
            "2026-12-24T15:00:00Z",
            "2026-12-30T12:00:00Z",
            true);
    otherProduct =
        row(
            PRODUCT_B,
            2,
            "Battery",
            "Other product",
            "2026-12-24T06:00:00Z",
            "2026-12-24T12:00:00Z",
            false);
    otherCategory =
        row(
            PRODUCT_C,
            2,
            "Battery",
            "Other category",
            "2026-12-24T07:00:00Z",
            "2026-12-25T08:00:00Z",
            false);
  }

  @Test
  void allGroupsCombineWithAndAndPaginationCountsOnlyTheirMatches() throws Exception {
    Map<String, String> filters =
        Map.of(
            "productId",
            PRODUCT_A.toString(),
            "categoryId",
            CATEGORY_A.toString(),
            "ratingFrom",
            "1",
            "ratingTo",
            "2",
            "dateFrom",
            "2026-12-24",
            "dateTo",
            "2026-12-24",
            "searchText",
            "  bAtTeRy  ",
            "sort",
            "rating,desc",
            "size",
            "1");
    for (String token : List.of(customerToken, adminToken)) {
      JsonNode page = page(filters, token);
      assertIds(page, start);
      assertThat(page.get("totalElements").asInt()).isEqualTo(2);
      assertThat(page.get("totalPages").asInt()).isEqualTo(2);
      assertThat(page.get("first").asBoolean()).isTrue();
      assertThat(page.get("last").asBoolean()).isFalse();
      var second = new HashMap<>(filters);
      second.put("page", "1");
      JsonNode last = page(second, token);
      assertIds(last, end);
      assertThat(last.get("last").asBoolean()).isTrue();
      second.put("page", "2147483647");
      JsonNode beyond = page(second, token);
      assertIds(beyond);
      assertThat(beyond.get("totalElements").asInt()).isEqualTo(2);
      assertThat(beyond.get("last").asBoolean()).isTrue();
    }
    assertIds(
        page(
            Map.of("productId", PRODUCT_A.toString(), "categoryId", CATEGORY_B.toString()),
            customerToken));
    assertIds(page(Map.of("productId", UUID.randomUUID().toString()), customerToken));
    assertIds(page(Map.of("categoryId", UUID.randomUUID().toString()), adminToken));
  }

  @Test
  void eachRatingFormIsInclusiveAndCanHaveOnlyOneBound() throws Exception {
    assertIdsUnordered(
        page(Map.of("rating", "2"), customerToken),
        before,
        start,
        after,
        otherProduct,
        otherCategory);
    assertIdsUnordered(
        page(Map.of("ratingFrom", "1", "ratingTo", "2"), customerToken),
        before,
        start,
        end,
        after,
        otherProduct,
        otherCategory);
    assertIds(page(Map.of("ratingFrom", "3"), customerToken), middle);
    assertIds(page(Map.of("ratingTo", "1"), customerToken), end);
    assertIds(page(Map.of("ratingFrom", "3", "ratingTo", "3"), customerToken), middle);
    assertThat(ids(page(Map.of("ratingFrom", "1", "ratingTo", "5"), customerToken))).hasSize(7);
  }

  @Test
  void utcCalendarRangeIncludesWholeDaysAndFiltersCreatedNotUpdatedTime() throws Exception {
    JsonNode day = page(Map.of("dateFrom", "2026-12-24", "dateTo", "2026-12-24"), customerToken);
    assertIdsUnordered(day, start, middle, end, otherProduct, otherCategory);
    assertThat(ids(day))
        .doesNotContain(before.id().toString(), after.id().toString(), deleted.id().toString());
    assertIdsUnordered(
        page(Map.of("dateFrom", "2026-12-24"), customerToken),
        start,
        middle,
        end,
        after,
        otherProduct,
        otherCategory);
    assertIdsUnordered(
        page(Map.of("dateTo", "2026-12-24"), customerToken),
        before,
        start,
        middle,
        end,
        otherProduct,
        otherCategory);
    assertIdsUnordered(
        page(Map.of("dateTo", "9999-12-31"), customerToken),
        before,
        start,
        middle,
        end,
        after,
        otherProduct,
        otherCategory);
    assertIds(page(Map.of("dateFrom", "0000-01-01", "dateTo", "0000-01-01"), customerToken));
  }

  @ParameterizedTest
  @ValueSource(strings = {"2024-02-29", "2026-03-29", "2026-10-25"})
  void leapAndDstDaysHaveTheSameUtcInclusiveExclusiveBoundaries(String date) throws Exception {
    Instant lower =
        java.time.LocalDate.parse(date).atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
    Instant upper = lower.plusSeconds(86400);
    row(
        PRODUCT_A,
        4,
        null,
        "Outside before",
        lower.minusNanos(1000).toString(),
        lower.toString(),
        false);
    Row first = row(PRODUCT_A, 4, null, "Inclusive", lower.toString(), lower.toString(), false);
    Row last =
        row(
            PRODUCT_A,
            4,
            null,
            "Inclusive end",
            upper.minusNanos(1000).toString(),
            upper.toString(),
            false);
    row(PRODUCT_A, 4, null, "Outside after", upper.toString(), upper.toString(), false);
    assertIds(page(Map.of("dateFrom", date, "dateTo", date), customerToken), last, first);
  }

  @Test
  void searchIsLiteralCaseInsensitiveTitleOrContentAndCannotEscapeOtherGroups() throws Exception {
    Row literal =
        row(
            PRODUCT_A,
            4,
            "100%_\\Literal",
            "Unique",
            "2026-12-24T10:00:00Z",
            "2026-12-24T10:00:00Z",
            false);
    Row similar =
        row(
            PRODUCT_B,
            4,
            "100AXLiteral",
            "Ordinary",
            "2026-12-24T11:00:00Z",
            "2026-12-24T11:00:00Z",
            false);
    for (String search : List.of("%", "_", "\\", "%_\\", " 100%_\\lItErAl ")) {
      assertIds(page(Map.of("searchText", search), customerToken), literal);
    }
    assertIds(page(Map.of("searchText", "literal"), customerToken), similar, literal);
    assertIds(page(Map.of("searchText", "IN CONTENT"), customerToken), middle);
    assertIds(page(Map.of("searchText", "Zulu"), customerToken));
    assertIds(page(Map.of("searchText", "' OR 1=1 --"), customerToken));
    Row titleMatch =
        row(
            PRODUCT_A,
            2,
            "Needle",
            "No match here",
            "2026-12-24T13:00:00Z",
            "2026-12-24T13:00:00Z",
            false);
    Row contentMatch =
        row(PRODUCT_A, 2, null, "NEEDLE", "2026-12-24T14:00:00Z", "2026-12-24T14:00:00Z", false);
    row(PRODUCT_B, 2, null, "Needle", "2026-12-24T15:00:00Z", "2026-12-24T15:00:00Z", false);
    row(PRODUCT_A, 2, null, "Needle", "2026-12-24T16:00:00Z", "2026-12-24T16:00:00Z", true);
    assertIds(
        page(
            Map.of("productId", PRODUCT_A.toString(), "rating", "2", "searchText", "needle"),
            customerToken),
        contentMatch,
        titleMatch);
    assertThat(ids(page(Map.of("searchText", " \t\u2003 "), customerToken))).hasSize(12);
  }

  @Test
  void allSortsUseStoredValuesAndSameDirectionIdTieBreakersAcrossPages() throws Exception {
    for (String field : List.of("createdAt", "updatedAt", "rating", "productName")) {
      Comparator<Row> comparator =
          switch (field) {
            case "createdAt" -> Comparator.comparing(Row::created);
            case "updatedAt" -> Comparator.comparing(Row::updated);
            case "rating" -> Comparator.comparingInt(Row::rating);
            default -> Comparator.comparing(row -> names.get(row.product()));
          };
      comparator = comparator.thenComparing(row -> row.id().toString());
      for (String direction : List.of("asc", "DESC")) {
        Comparator<Row> order = direction.equals("asc") ? comparator : comparator.reversed();
        List<String> expected =
            rows.stream()
                .filter(row -> !row.deleted())
                .sorted(order)
                .map(row -> row.id().toString())
                .toList();
        assertThat(ids(page(Map.of("sort", field + "," + direction, "size", "100"), customerToken)))
            .containsExactlyElementsOf(expected);
        List<String> paged = new ArrayList<>();
        for (int page = 0; page < 4; page++) {
          JsonNode result =
              page(
                  Map.of(
                      "sort", field + "," + direction, "size", "2", "page", Integer.toString(page)),
                  customerToken);
          assertThat(result.get("totalElements").asInt()).isEqualTo(7);
          assertThat(result.get("totalPages").asInt()).isEqualTo(4);
          paged.addAll(ids(result));
        }
        assertThat(paged).containsExactlyElementsOf(expected).doesNotHaveDuplicates();
      }
    }
  }

  @Test
  void defaultAndExplicitCreatedSortUseIdToResolveTimestampTies() throws Exception {
    jdbc.update("update reviews set created_at='2026-12-24T10:00:00Z'");
    List<String> expected =
        rows.stream()
            .filter(row -> !row.deleted())
            .map(row -> row.id().toString())
            .sorted(Comparator.reverseOrder())
            .toList();
    assertThat(ids(page(Map.of(), customerToken))).containsExactlyElementsOf(expected);
    assertThat(ids(page(Map.of("sort", "createdAt,desc"), customerToken)))
        .containsExactlyElementsOf(expected);
    assertThat(ids(page(Map.of("sort", "createdAt,asc"), customerToken)))
        .containsExactlyElementsOf(expected.reversed());
  }

  @Test
  void filtersAndProductSortUseCurrentCategoryAndNamesWithoutHidingInactiveHistory()
      throws Exception {
    jdbc.update(
        "update products set category_id=?, name='Aardvark',active=false where id=?",
        CATEGORY_B,
        PRODUCT_A);
    jdbc.update(
        "update categories set active=false,name='Renamed category' where id=?", CATEGORY_B);
    assertIds(page(Map.of("categoryId", CATEGORY_A.toString()), customerToken), otherProduct);
    assertIdsUnordered(
        page(Map.of("categoryId", CATEGORY_B.toString()), customerToken),
        before,
        start,
        middle,
        end,
        after,
        otherCategory);
    JsonNode result =
        page(
            Map.of(
                "productId",
                PRODUCT_A.toString(),
                "categoryId",
                CATEGORY_B.toString(),
                "sort",
                "productName,asc"),
            customerToken);
    assertThat(ids(result)).hasSize(5);
    for (JsonNode review : result.get("content")) {
      assertThat(review.get("categoryId").asText()).isEqualTo(CATEGORY_B.toString());
      assertThat(review.get("categoryName").asText()).isEqualTo("Renamed category");
      assertThat(review.get("productName").asText()).isEqualTo("Aardvark");
    }
    List<String> sorted = ids(page(Map.of("sort", "productName,asc"), customerToken));
    assertThat(sorted.subList(0, 5))
        .containsExactlyElementsOf(
            rows.stream()
                .filter(row -> !row.deleted() && row.product().equals(PRODUCT_A))
                .map(row -> row.id().toString())
                .sorted()
                .toList());
  }

  @Test
  void sharedSpecificationAndFullPageFetchPlanAgreeWithHttpCountsWithoutNPlusOne()
      throws Exception {
    var filters = new LinkedMultiValueMap<String, String>();
    Map.of(
            "productId",
            PRODUCT_A.toString(),
            "ratingFrom",
            "1",
            "ratingTo",
            "2",
            "dateFrom",
            "2026-12-24",
            "dateTo",
            "2026-12-24",
            "searchText",
            "battery")
        .forEach(filters::add);
    ReviewFilter filter = ReviewFilter.fromQuery(filters);
    assertThat(reviews.count(ReviewSpecifications.matching(filter))).isEqualTo(2);
    var parameters = new LinkedMultiValueMap<>(filters);
    parameters.add("sort", "productName,asc");
    parameters.add("size", "2");
    var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    statistics.setStatisticsEnabled(true);
    statistics.clear();
    try {
      var result = service.list(ReviewListQuery.parse(parameters));
      assertThat(result.content()).hasSize(2);
      assertThat(result.totalElements()).isEqualTo(2);
      assertThat(result.content())
          .extracting(ReviewResponse::id)
          .containsExactly(start.id(), end.id());
      assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    } finally {
      statistics.setStatisticsEnabled(false);
    }
    assertThat(
            ids(
                page(
                    Map.of("productId", PRODUCT_A.toString().toUpperCase(java.util.Locale.ROOT)),
                    customerToken)))
        .hasSize(5)
        .doesNotContain(deleted.id().toString());
  }

  @ParameterizedTest
  @CsvSource(
      value = {
        "rating|0",
        "rating|6",
        "ratingFrom|0",
        "ratingTo|6",
        "rating|2.5",
        "rating|2147483648",
        "productId|bad",
        "productId|1-1-1-1-1",
        "categoryId|bad",
        "dateFrom|2026-02-29",
        "dateTo|2026-02-30",
        "dateFrom|2026-12-24T00:00:00Z",
        "dateTo|2026-12-24+04:00",
        "dateFrom|2026-1-01",
        "dateTo|10000-01-01",
        "sort|id,asc",
        "sort|product.name,asc",
        "sort|sentiment,asc",
        "sort|createdAt,wrong",
        "sort|createdAt,asc,id,asc",
        "sort|createdAt;drop table reviews,asc",
        "sentiment|NEGATIVE",
        "analysisStatus|COMPLETED",
        "search|battery",
        "userId|bad",
        "active|false",
        "page|-1",
        "size|101"
      },
      delimiter = '|')
  void invalidFiltersAlwaysReturnSafeCanonical400(String key, String value) throws Exception {
    assertError(query(Map.of(key, value), customerToken), 400, "INVALID_FILTER");
  }

  @Test
  void invalidCombinationsEmptyValuesOversizedSearchAndRepeatedParametersAre400() throws Exception {
    for (Map<String, String> parameters :
        List.of(
            Map.of("rating", "2", "ratingFrom", "1"),
            Map.of("rating", "2", "ratingTo", "4"),
            Map.of("ratingFrom", "4", "ratingTo", "2"),
            Map.of("dateFrom", "2026-12-25", "dateTo", "2026-12-24"),
            Map.of("searchText", "x".repeat(201)),
            Map.of("searchText", "null\u0000byte"))) {
      assertError(query(parameters, customerToken), 400, "INVALID_FILTER");
    }
    for (String parameter :
        List.of(
            "productId",
            "categoryId",
            "rating",
            "ratingFrom",
            "ratingTo",
            "dateFrom",
            "dateTo",
            "sort",
            "page",
            "size")) {
      assertError(query(Map.of(parameter, ""), customerToken), 400, "INVALID_FILTER");
    }
    for (String repeated :
        List.of(
            "sort=createdAt,desc&sort=rating,asc",
            "rating=2&rating=3",
            "searchText=battery&searchText=battery",
            "dateTo=2026-12-24&dateTo=2026-12-24",
            "page=0&page=0",
            "productId=" + PRODUCT_A + "&productId=" + PRODUCT_A)) {
      URI uri = URI.create(http.getRootUri() + "/api/v1/reviews?" + repeated);
      assertError(exchange(uri, customerToken), 400, "INVALID_FILTER");
    }
  }

  @Test
  void authenticationDtoShapeAndExportAuthorizationAreCurrent() throws Exception {
    assertError(query(Map.of("rating", "2"), null), 401, "AUTHENTICATION_FAILED");
    JsonNode result = page(Map.of("rating", "2"), customerToken);
    assertThat(result.get("content").get(0).size()).isEqualTo(11);
    assertThat(json.writeValueAsString(result))
        .doesNotContain("userId", "email", "password", "version", "sentiment", "analysisStatus");
    jdbc.update("update users set enabled=false where id=?", readerId);
    assertError(query(Map.of("rating", "2"), customerToken), 401, "AUTHENTICATION_FAILED");
    assertThat(
            exchange(URI.create(http.getRootUri() + "/api/v1/reviews/export?rating=2"), adminToken)
                .getStatusCode()
                .value())
        .isEqualTo(200);
  }

  private void product(UUID id, UUID category, String name) {
    jdbc.update(
        "insert into products(id,category_id,sku,name,created_at,updated_at) values (?,?,?,?,now(),now())",
        id,
        category,
        "SKU-" + id.toString().substring(24),
        name);
    names.put(id, name);
  }

  @Test
  void csvExportsWholeMatchingSetWithExactlyTheListOrderAndFields() throws Exception {
    for (String sort :
        List.of(
            "createdAt,desc",
            "createdAt,asc",
            "updatedAt,desc",
            "rating,asc",
            "rating,desc",
            "productName,asc",
            "productName,desc")) {
      Map<String, String> filters =
          Map.of(
              "categoryId",
              CATEGORY_A.toString(),
              "ratingFrom",
              "1",
              "ratingTo",
              "3",
              "dateFrom",
              "2026-12-24",
              "dateTo",
              "2026-12-24",
              "searchText",
              "  BaTtErY ",
              "sort",
              sort);
      JsonNode list = page(filters, adminToken);
      var response = export(filters, adminToken);
      assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
      assertThat(response.getHeaders().getContentType().toString())
          .isEqualTo("text/csv;charset=UTF-8");
      assertThat(response.getHeaders().getFirst("Content-Disposition"))
          .isEqualTo("attachment; filename=\"reviews.csv\"");
      assertThat(response.getHeaders().getFirst("Cache-Control")).isEqualTo("no-store");
      try (var parser = csv(response.getBody())) {
        assertThat(parser.getHeaderNames())
            .containsExactly(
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
        var records = parser.getRecords();
        assertThat(records).hasSize(4);
        assertThat(records.stream().map(record -> record.get("id")))
            .containsExactlyElementsOf(ids(list));
        for (int index = 0; index < records.size(); index++) {
          for (String field : parser.getHeaderNames()) {
            JsonNode value = list.get("content").get(index).get(field);
            assertThat(records.get(index).get(field))
                .isEqualTo(value.isNull() ? "" : value.asText());
          }
        }
      }
    }
    assertThat(export(Map.of("productId", UUID.randomUUID().toString()), adminToken).getBody())
        .isEqualTo(
            "id,productId,productName,categoryId,categoryName,rating,title,content,authorName,createdAt,updatedAt\r\n");
  }

  @Test
  void csvPreservesUnicodeAndRawDatabaseTextWhileNeutralizingEveryTextColumn() throws Exception {
    jdbc.update("update products set name='  =Product',active=false where id=?", PRODUCT_A);
    jdbc.update("update categories set name='@Category',active=false where id=?", CATEGORY_A);
    jdbc.update(
        "update users set display_name='+Author' where id=(select user_id from reviews where id=?)",
        start.id());
    String content = " \t=中文,\"quote\"\r\nnext line 😀";
    jdbc.update("update reviews set title='-Title',content=? where id=?", content, start.id());
    try (var parser =
        csv(
            export(Map.of("productId", PRODUCT_A.toString(), "searchText", "中文"), adminToken)
                .getBody())) {
      var record = parser.getRecords().getFirst();
      assertThat(record.get("productName")).isEqualTo("'  =Product");
      assertThat(record.get("categoryName")).isEqualTo("'@Category");
      assertThat(record.get("authorName")).isEqualTo("'+Author");
      assertThat(record.get("title")).isEqualTo("'-Title");
      assertThat(record.get("content")).isEqualTo("'" + content);
    }
    assertThat(
            jdbc.queryForObject("select content from reviews where id=?", String.class, start.id()))
        .isEqualTo(content);
  }

  @Test
  void csvLimitIsInclusiveAndExcessReturnsJsonBeforeAttachmentHeaders() throws Exception {
    jdbc.update("delete from reviews");
    jdbc.update(
        """
        insert into users(id,email,password_hash,display_name,role,enabled,created_at,updated_at)
        select md5('csv-user-'||g)::uuid,'csv-'||g||'@example.test',?,'Bulk author','CUSTOMER',true,now(),now()
        from generate_series(1,5001) g
        """,
        hash);
    jdbc.update(
        """
        insert into reviews(id,user_id,product_id,rating,title,content,created_at,updated_at,deleted_at,version)
        select md5('csv-review-'||g)::uuid,md5('csv-user-'||g)::uuid,?,2,null,'Synthetic bulk text',
        '2026-12-24T12:00:00Z'::timestamptz,'2026-12-24T12:00:00Z'::timestamptz,
        case when g=5001 then now() else null end,0 from generate_series(1,5001) g
        """,
        PRODUCT_A);
    try (var parser = csv(export(Map.of(), adminToken).getBody())) {
      assertThat(parser.getRecords()).hasSize(5000);
    }
    jdbc.update("update reviews set deleted_at=null");
    var excess = export(Map.of(), adminToken);
    assertError(excess, 422, "EXPORT_LIMIT_EXCEEDED");
    assertThat(excess.getHeaders().getFirst("Content-Disposition")).isNull();
    assertThat(
            excess
                .getHeaders()
                .getContentType()
                .isCompatibleWith(org.springframework.http.MediaType.APPLICATION_JSON))
        .isTrue();
    try (var parser = csv(export(Map.of("rating", "1"), adminToken).getBody())) {
      assertThat(parser.getRecords()).isEmpty();
    }
    assertError(export(Map.of("page", "0"), adminToken), 400, "INVALID_FILTER");
  }

  @Test
  void csvQueryRequiresAdminEvenWhenCalledOutsideHttp() {
    assertThatThrownBy(
            () ->
                exportQuery.fetch(
                    ReviewFilter.fromQuery(new LinkedMultiValueMap<>()),
                    ReviewSort.parse(null),
                    users.requireEnabled(readerId)))
        .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
  }

  @Test
  void csvUsesOneSelectAndReturnsDetachedDtos() {
    var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    statistics.setStatisticsEnabled(true);
    var admin =
        users.requireEnabled(
            jdbc.queryForObject(
                "select id from users where email='admin@example.test'", UUID.class));
    statistics.clear();
    try {
      var result =
          exportQuery.fetch(
              ReviewFilter.fromQuery(new LinkedMultiValueMap<>()), ReviewSort.parse(null), admin);
      assertThat(result).hasSize(7);
      assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
      assertThat(
              org.springframework.transaction.support.TransactionSynchronizationManager
                  .isActualTransactionActive())
          .isFalse();
      assertThat(result).extracting(ReviewResponse::productName).doesNotContainNull();
    } finally {
      statistics.setStatisticsEnabled(false);
    }
  }

  @Test
  void csvRejectsBadQueriesAndHonorsCurrentDatabaseRoleAndEnabledState() throws Exception {
    assertError(export(Map.of(), null), 401, "AUTHENTICATION_FAILED");
    assertError(export(Map.of(), customerToken), 403, "ACCESS_DENIED");
    for (Map<String, String> invalid :
        List.of(
            Map.of("page", "0"),
            Map.of("size", "20"),
            Map.of("sort", "id,asc"),
            Map.of("rating", "2", "ratingTo", "3"),
            Map.of("dateFrom", "2026-02-30"),
            Map.of("sentiment", "NEGATIVE"),
            Map.of("analysisStatus", "COMPLETED"))) {
      var response = export(invalid, adminToken);
      assertError(response, 400, "INVALID_FILTER");
      assertThat(response.getHeaders().getFirst("Content-Disposition")).isNull();
    }
    assertError(
        exchange(
            URI.create(
                http.getRootUri() + "/api/v1/reviews/export?sort=rating,asc&sort=rating,asc"),
            adminToken),
        400,
        "INVALID_FILTER");
    jdbc.update("update users set role='CUSTOMER' where email='admin@example.test'");
    assertError(export(Map.of(), adminToken), 403, "ACCESS_DENIED");
    jdbc.update("update users set role='ADMIN' where id=?", readerId);
    assertThat(export(Map.of(), customerToken).getStatusCode().value()).isEqualTo(200);
    jdbc.update("update users set enabled=false where id=?", readerId);
    assertError(export(Map.of(), customerToken), 401, "AUTHENTICATION_FAILED");
  }

  private ResponseEntity<String> export(Map<String, String> filters, String token) {
    var builder = UriComponentsBuilder.fromUriString(http.getRootUri() + "/api/v1/reviews/export");
    filters.forEach((key, value) -> builder.queryParam(key, "{" + key + "}"));
    return exchange(builder.encode().buildAndExpand(filters).toUri(), token);
  }

  private org.apache.commons.csv.CSVParser csv(String body) throws java.io.IOException {
    return org.apache.commons.csv.CSVFormat.RFC4180
        .builder()
        .setHeader()
        .setSkipHeaderRecord(true)
        .get()
        .parse(new java.io.StringReader(body));
  }

  private Row row(
      UUID product,
      int rating,
      String title,
      String content,
      String created,
      String updated,
      boolean deleted) {
    int number = rows.size() + 1;
    UUID id = UUID.fromString("40000000-0000-0000-0000-%012d".formatted(number));
    var author =
        users.createCustomer(
            "author-" + number + "@example.test", hash, "Fixture Author " + number);
    Row row = new Row(id, product, rating, Instant.parse(created), Instant.parse(updated), deleted);
    jdbc.update(
        "insert into reviews(id,user_id,product_id,rating,title,content,created_at,updated_at,deleted_at,version) values (?,?,?,?,?,?,?,?,?,?)",
        id,
        author.id(),
        product,
        rating,
        title,
        content,
        Timestamp.from(row.created()),
        Timestamp.from(row.updated()),
        deleted ? Timestamp.from(Instant.parse("2026-12-31T12:00:00Z")) : null,
        deleted ? 1L : 0L);
    rows.add(row);
    return row;
  }

  private ResponseEntity<String> query(Map<String, String> values, String token) {
    var builder = UriComponentsBuilder.fromUriString(http.getRootUri() + "/api/v1/reviews");
    values.forEach((key, value) -> builder.queryParam(key, "{" + key + "}"));
    return exchange(builder.encode().buildAndExpand(values).toUri(), token);
  }

  private ResponseEntity<String> exchange(URI uri, String token) {
    HttpHeaders headers = new HttpHeaders();
    if (token != null) {
      headers.setBearerAuth(token);
    }
    return http.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), String.class);
  }

  private JsonNode page(Map<String, String> values, String token) throws Exception {
    var response = query(values, token);
    assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
    return json.readTree(response.getBody());
  }

  private static List<String> ids(JsonNode page) {
    return page.get("content").findValuesAsText("id");
  }

  private static void assertIds(JsonNode page, Row... expected) {
    assertThat(ids(page))
        .containsExactly(
            java.util.Arrays.stream(expected)
                .map(row -> row.id().toString())
                .toArray(String[]::new));
  }

  private static void assertIdsUnordered(JsonNode page, Row... expected) {
    assertThat(ids(page))
        .containsExactlyInAnyOrder(
            java.util.Arrays.stream(expected)
                .map(row -> row.id().toString())
                .toArray(String[]::new));
  }

  private void assertError(ResponseEntity<String> response, int status, String code)
      throws Exception {
    assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(status);
    JsonNode error = json.readTree(response.getBody());
    assertThat(error.get("code").asText()).isEqualTo(code);
    assertThat(error.get("fieldErrors").isObject()).isTrue();
    assertThat(error.get("correlationId").asText())
        .isEqualTo(response.getHeaders().getFirst("X-Correlation-ID"));
    assertThat(response.getBody())
        .doesNotContain(
            "PSQLException", "InvalidDataAccess", "null\u0000byte", "drop table reviews");
  }

  private record Row(
      UUID id, UUID product, int rating, Instant created, Instant updated, boolean deleted) {}
}
