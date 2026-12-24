package com.example.feedback.csv;

import com.example.feedback.review.ReviewResponse;
import java.io.IOException;
import java.io.Writer;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.stereotype.Component;

@Component
public class ReviewCsvWriter {
  static final String[] HEADER = {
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
    "updatedAt"
  };

  void write(List<ReviewResponse> reviews, Writer output) throws IOException {
    // Do not close a servlet-owned writer.
    CSVPrinter csv = new CSVPrinter(output, CSVFormat.RFC4180.builder().setHeader(HEADER).get());
    for (ReviewResponse review : reviews) {
      csv.printRecord(
          review.id(),
          review.productId(),
          safe(review.productName()),
          review.categoryId(),
          safe(review.categoryName()),
          review.rating(),
          safe(review.title()),
          safe(review.content()),
          safe(review.authorName()),
          review.createdAt(),
          review.updatedAt());
    }
    csv.flush();
  }

  static String safe(String value) {
    if (value == null) {
      return "";
    }
    for (int offset = 0; offset < value.length(); ) {
      int character = value.codePointAt(offset);
      if (character == '\t'
          || character == '\r'
          || character == '\n'
          || character == '='
          || character == '+'
          || character == '-'
          || character == '@') {
        return "'" + value;
      }
      if (!Character.isWhitespace(character)
          && !Character.isSpaceChar(character)
          && character != 0xfeff) {
        break;
      }
      offset += Character.charCount(character);
    }
    return value;
  }
}
