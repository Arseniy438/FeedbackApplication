package com.example.feedback.review;

import com.example.feedback.common.ApiProblemException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;

public record ReviewFilter(
    UUID productId,
    UUID categoryId,
    Integer rating,
    Integer ratingFrom,
    Integer ratingTo,
    LocalDate dateFrom,
    LocalDate dateTo,
    String searchText) {
  public static final Set<String> PARAMETERS =
      Set.of(
          "productId",
          "categoryId",
          "rating",
          "ratingFrom",
          "ratingTo",
          "dateFrom",
          "dateTo",
          "searchText");

  public ReviewFilter {
    checkRating(rating);
    checkRating(ratingFrom);
    checkRating(ratingTo);
    if ((rating != null && (ratingFrom != null || ratingTo != null))
        || (ratingFrom != null && ratingTo != null && ratingFrom > ratingTo)) {
      throw invalid();
    }
    checkDate(dateFrom);
    checkDate(dateTo);
    if (dateFrom != null && dateTo != null && dateFrom.isAfter(dateTo)) {
      throw invalid();
    }
    if (searchText != null) {
      searchText = searchText.strip();
      if (searchText.length() > 200 || searchText.indexOf('\0') >= 0) {
        throw invalid();
      }
      if (searchText.isBlank()) {
        searchText = null;
      }
    }
  }

  public static ReviewFilter fromQuery(MultiValueMap<String, String> parameters) {
    requireSingleAllowed(parameters, PARAMETERS);
    try {
      return new ReviewFilter(
          uuid(parameters.getFirst("productId")), uuid(parameters.getFirst("categoryId")),
          integer(parameters.getFirst("rating")), integer(parameters.getFirst("ratingFrom")),
          integer(parameters.getFirst("ratingTo")), date(parameters.getFirst("dateFrom")),
          date(parameters.getFirst("dateTo")), parameters.getFirst("searchText"));
    } catch (IllegalArgumentException | DateTimeException exception) {
      throw invalid();
    }
  }

  public Instant createdFromInclusive() {
    return dateFrom == null ? null : dateFrom.atStartOfDay(ZoneOffset.UTC).toInstant();
  }

  public Instant createdBeforeExclusive() {
    return dateTo == null ? null : dateTo.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
  }

  static void requireSingleAllowed(MultiValueMap<String, String> parameters, Set<String> allowed) {
    parameters.forEach(
        (key, values) -> {
          if (!allowed.contains(key)
              || values == null
              || values.size() != 1
              || values.getFirst() == null) {
            throw invalid();
          }
        });
  }

  static ApiProblemException invalid() {
    return new ApiProblemException(
        HttpStatus.BAD_REQUEST, "INVALID_FILTER", "Invalid review query parameters");
  }

  private static void checkRating(Integer value) {
    if (value != null && (value < 1 || value > 5)) {
      throw invalid();
    }
  }

  private static void checkDate(LocalDate value) {
    if (value != null && (value.getYear() < 0 || value.getYear() > 9999)) {
      throw invalid();
    }
  }

  private static Integer integer(String value) {
    return value == null ? null : Integer.valueOf(value);
  }

  private static UUID uuid(String value) {
    if (value == null) {
      return null;
    }
    UUID id = UUID.fromString(value);
    if (!id.toString().equalsIgnoreCase(value)) {
      throw invalid();
    }
    return id;
  }

  private static LocalDate date(String value) {
    if (value == null) {
      return null;
    }
    if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
      throw invalid();
    }
    return LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE);
  }

  @Override
  public String toString() {
    return "ReviewFilter[redacted]";
  }
}
