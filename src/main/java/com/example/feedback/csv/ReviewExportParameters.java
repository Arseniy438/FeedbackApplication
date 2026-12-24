package com.example.feedback.csv;

import com.example.feedback.common.ApiProblemException;
import com.example.feedback.review.ReviewFilter;
import com.example.feedback.review.ReviewSort;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

record ReviewExportParameters(ReviewFilter filter, Sort sort) {
  static ReviewExportParameters parse(MultiValueMap<String, String> parameters) {
    var filters = new LinkedMultiValueMap<String, String>();
    parameters.forEach(
        (key, values) -> {
          if ((!ReviewFilter.PARAMETERS.contains(key) && !key.equals("sort"))
              || values == null
              || values.size() != 1
              || values.getFirst() == null) {
            throw new ApiProblemException(
                HttpStatus.BAD_REQUEST, "INVALID_FILTER", "Invalid review query parameters");
          }
          if (!key.equals("sort")) {
            filters.put(key, List.copyOf(values));
          }
        });
    return new ReviewExportParameters(
        ReviewFilter.fromQuery(filters), ReviewSort.parse(parameters.getFirst("sort")));
  }
}
