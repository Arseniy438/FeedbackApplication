package com.example.feedback.review;

import com.example.feedback.common.ApiProblemException;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;

record ReviewPageQuery(Pageable pageable) {
  static ReviewPageQuery parse(MultiValueMap<String, String> parameters) {
    parameters.forEach(
        (key, values) -> {
          if (!Set.of("page", "size").contains(key)
              || values.size() != 1
              || values.getFirst() == null) {
            throw invalid();
          }
        });
    try {
      int page = parameters.containsKey("page") ? Integer.parseInt(parameters.getFirst("page")) : 0;
      int size =
          parameters.containsKey("size") ? Integer.parseInt(parameters.getFirst("size")) : 20;
      if (page < 0 || size < 1 || size > 100) {
        throw invalid();
      }
      return new ReviewPageQuery(
          PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
    } catch (IllegalArgumentException exception) {
      throw invalid();
    }
  }

  private static ApiProblemException invalid() {
    return new ApiProblemException(
        HttpStatus.BAD_REQUEST, "INVALID_FILTER", "Invalid review query parameters");
  }
}
