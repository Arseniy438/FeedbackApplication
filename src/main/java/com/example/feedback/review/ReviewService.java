package com.example.feedback.review;

import com.example.feedback.catalog.CatalogService;
import com.example.feedback.common.ApiProblemException;
import com.example.feedback.common.PageResponse;
import com.example.feedback.user.CurrentUser;
import com.example.feedback.user.Role;
import com.example.feedback.user.UserService;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReviewService {
  private final ReviewRepository reviews;
  private final CatalogService catalog;
  private final UserService users;
  private final Clock clock;

  public ReviewService(
      ReviewRepository reviews, CatalogService catalog, UserService users, Clock clock) {
    this.reviews = reviews;
    this.catalog = catalog;
    this.users = users;
    this.clock = clock;
  }

  @Transactional
  public ReviewResponse create(ReviewCreateRequest request, CurrentUser user) {
    var product = catalog.requireReviewableProduct(request.productId());
    var author = users.requireEnabledAccount(user.id());
    return ReviewResponse.from(
        reviews.saveAndFlush(
            new Review(
                UUID.randomUUID(),
                author,
                product,
                request.rating(),
                request.title(),
                request.content(),
                now())));
  }

  @Transactional(readOnly = true)
  public ReviewResponse get(UUID id) {
    return ReviewResponse.from(requireLive(id));
  }

  @Transactional(readOnly = true)
  public PageResponse<ReviewResponse> list(ReviewListQuery query) {
    var specification = ReviewSpecifications.matching(query.filter());
    var page =
        query.pageable().getOffset() > Integer.MAX_VALUE
            ? new PageImpl<Review>(List.of(), query.pageable(), reviews.count(specification))
            : reviews.findAll(specification, query.pageable());
    return PageResponse.from(page.map(ReviewResponse::from));
  }

  @Transactional
  public ReviewResponse patch(UUID id, ReviewPatchRequest request, CurrentUser user) {
    Review review = requireLive(id);
    requireOwnerOrAdmin(review, user);
    if (request.empty()) {
      throw ApiProblemException.emptyPatch();
    }
    review.update(
        request.getRating() == null ? review.getRating() : request.getRating(),
        request.hasTitle() ? request.getTitle() : review.getTitle(),
        request.getContent() == null ? review.getContent() : request.getContent(),
        now());
    reviews.flush();
    return ReviewResponse.from(review);
  }

  @Transactional
  public void delete(UUID id, CurrentUser user) {
    Review review = requireLive(id);
    requireOwnerOrAdmin(review, user);
    review.softDelete(now());
    reviews.flush();
  }

  private Review requireLive(UUID id) {
    return reviews
        .findByIdAndDeletedAtIsNull(id)
        .orElseThrow(() -> ApiProblemException.notFound("Review not found"));
  }

  private static void requireOwnerOrAdmin(Review review, CurrentUser user) {
    if (user.role() != Role.ADMIN && !review.getUser().getId().equals(user.id())) {
      throw new AccessDeniedException("Access is denied");
    }
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }
}
