package com.example.feedback.review;

import com.example.feedback.common.ApiProblemException;
import com.example.feedback.user.CurrentUser;
import com.example.feedback.user.Role;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.query.QueryUtils;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Bounded snapshot query; callers serialize DTOs only after this transaction returns. */
@Service
public class ReviewExportQuery {
  public static final int MAX_ROWS = 5000;
  private final EntityManager entityManager;

  public ReviewExportQuery(EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @Transactional(readOnly = true)
  public List<ReviewResponse> fetch(ReviewFilter filter, Sort sort, CurrentUser user) {
    if (user.role() != Role.ADMIN) {
      throw new AccessDeniedException("Access is denied");
    }
    var builder = entityManager.getCriteriaBuilder();
    var query = builder.createQuery(Review.class);
    var root = query.from(Review.class);
    root.fetch("user");
    root.fetch("product").fetch("category");
    query
        .select(root)
        .where(ReviewSpecifications.matching(filter).toPredicate(root, query, builder));
    query.orderBy(QueryUtils.toOrders(sort, root, builder));
    var rows = entityManager.createQuery(query).setMaxResults(MAX_ROWS + 1).getResultList();
    if (rows.size() > MAX_ROWS) {
      throw new ApiProblemException(
          HttpStatus.UNPROCESSABLE_ENTITY,
          "EXPORT_LIMIT_EXCEEDED",
          "Export exceeds 5000 reviews; narrow the filters");
    }
    return rows.stream().map(ReviewResponse::from).toList();
  }
}
