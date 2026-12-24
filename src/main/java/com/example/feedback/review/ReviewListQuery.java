package com.example.feedback.review;

import java.util.HashSet;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

record ReviewListQuery(ReviewFilter filter, Pageable pageable) {
  static ReviewListQuery parse(MultiValueMap<String, String> parameters) {
    var allowed = new HashSet<>(ReviewFilter.PARAMETERS);
    allowed.addAll(java.util.Set.of("page", "size", "sort"));
    ReviewFilter.requireSingleAllowed(parameters, allowed);
    try {
      int page = parameters.containsKey("page") ? Integer.parseInt(parameters.getFirst("page")) : 0;
      int size =
          parameters.containsKey("size") ? Integer.parseInt(parameters.getFirst("size")) : 20;
      if (page < 0 || size < 1 || size > 100) {
        throw ReviewFilter.invalid();
      }
      var filters = new LinkedMultiValueMap<String, String>();
      parameters.forEach(
          (key, values) -> {
            if (ReviewFilter.PARAMETERS.contains(key)) {
              filters.put(key, java.util.List.copyOf(values));
            }
          });
      return new ReviewListQuery(
          ReviewFilter.fromQuery(filters),
          PageRequest.of(page, size, ReviewSort.parse(parameters.getFirst("sort"))));
    } catch (IllegalArgumentException exception) {
      throw ReviewFilter.invalid();
    }
  }
}
