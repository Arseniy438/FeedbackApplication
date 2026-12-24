package com.example.feedback.csv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.feedback.common.ApiProblemException;
import com.example.feedback.review.ReviewResponse;
import java.io.StringReader;
import java.io.StringWriter;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.commons.csv.CSVFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.LinkedMultiValueMap;

class ReviewCsvWriterTest {
  @ParameterizedTest
  @ValueSource(
      strings = {
        "=1+1",
        "+1",
        "-2",
        "@SUM(A1)",
        "\tvalue",
        "\rvalue",
        "\nvalue",
        "  =1",
        " \t=2",
        "\u2003+1",
        "\u00a0-1",
        "\ufeff@x",
        " \ntext"
      })
  void dangerousPrefixesAreNeutralizedWithoutLosingText(String text) {
    assertThat(ReviewCsvWriter.safe(text)).isEqualTo("'" + text);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"", " ordinary ", "text=1", "text\nsecond line", "'=1", "中文", "Привет", "😀"})
  void benignTextIsUnchanged(String text) {
    assertThat(ReviewCsvWriter.safe(text)).isEqualTo(text);
  }

  @Test
  void rfcCsvRoundTripsUnicodeQuotesCommasAndEmbeddedNewlines() throws Exception {
    UUID id = UUID.randomUUID();
    Instant timestamp = Instant.parse("2026-12-24T12:00:00Z");
    var review =
        new ReviewResponse(
            id,
            id,
            "  =Product",
            id,
            "@Category",
            2,
            null,
            "中文, \"quoted\"\r\nsecond line 😀",
            "+Author",
            timestamp,
            timestamp);
    var output = new StringWriter();
    new ReviewCsvWriter().write(List.of(review), output);
    assertThat(output.toString())
        .startsWith(String.join(",", ReviewCsvWriter.HEADER) + "\r\n")
        .doesNotStartWith("\ufeff")
        .endsWith("\r\n");
    try (var parser =
        CSVFormat.RFC4180
            .builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .get()
            .parse(new StringReader(output.toString()))) {
      assertThat(parser.getHeaderNames()).containsExactly(ReviewCsvWriter.HEADER);
      var record = parser.getRecords().getFirst();
      assertThat(record.get("productName")).isEqualTo("'  =Product");
      assertThat(record.get("categoryName")).isEqualTo("'@Category");
      assertThat(record.get("title")).isEmpty();
      assertThat(record.get("content")).isEqualTo(review.content());
      assertThat(record.get("authorName")).isEqualTo("'+Author");
      assertThat(record.get("createdAt")).isEqualTo(timestamp.toString());
    }
    assertThat(ReviewCsvWriter.safe(null)).isEmpty();
  }

  @Test
  void emptyExportHasOnlyHeaderAndDoesNotCloseCallerWriter() throws Exception {
    var output = new StringWriter();
    new ReviewCsvWriter().write(List.of(), output);
    assertThat(output.toString()).isEqualTo(String.join(",", ReviewCsvWriter.HEADER) + "\r\n");
  }

  @ParameterizedTest
  @ValueSource(strings = {"page", "size", "unknown", "sentiment", "analysisStatus"})
  void exportRejectsPaginationAndUnknownFields(String field) {
    var values = new LinkedMultiValueMap<String, String>();
    values.add(field, "0");
    assertThatThrownBy(() -> ReviewExportParameters.parse(values))
        .isInstanceOf(ApiProblemException.class);
  }

  @Test
  void parsesCommonFiltersAndSortButRejectsEveryDuplicate() {
    var values = new LinkedMultiValueMap<String, String>();
    values.add("rating", "2");
    values.add("searchText", " literal ");
    values.add("sort", "productName,asc");
    var parsed = ReviewExportParameters.parse(values);
    assertThat(parsed.filter().rating()).isEqualTo(2);
    assertThat(parsed.filter().searchText()).isEqualTo("literal");
    assertThat(parsed.sort().getOrderFor("product.name")).isNotNull();
    for (String field : List.of("rating", "searchText", "sort")) {
      var duplicate = new LinkedMultiValueMap<>(values);
      duplicate.add(field, values.getFirst(field));
      assertThatThrownBy(() -> ReviewExportParameters.parse(duplicate))
          .isInstanceOf(ApiProblemException.class);
    }
  }
}
