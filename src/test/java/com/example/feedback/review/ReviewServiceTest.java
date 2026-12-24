package com.example.feedback.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.feedback.catalog.CatalogService;
import com.example.feedback.catalog.Category;
import com.example.feedback.catalog.Product;
import com.example.feedback.common.ApiProblemException;
import com.example.feedback.user.AppUser;
import com.example.feedback.user.CurrentUser;
import com.example.feedback.user.Role;
import com.example.feedback.user.UserService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

class ReviewServiceTest {
  private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
  private final ReviewRepository reviews = mock(ReviewRepository.class);
  private final CatalogService catalog = mock(CatalogService.class);
  private final UserService users = mock(UserService.class);
  private final ReviewService service =
      new ReviewService(reviews, catalog, users, Clock.fixed(NOW, ZoneOffset.UTC));
  private final AppUser author = mock(AppUser.class);
  private final Product product = mock(Product.class);
  private final Category category = mock(Category.class);
  private final CurrentUser owner =
      new CurrentUser(UUID.randomUUID(), "owner@example.test", "Owner", Role.CUSTOMER, NOW);

  @BeforeEach
  void fixture() {
    when(author.getId()).thenReturn(owner.id());
    when(author.getDisplayName()).thenReturn("Owner");
    when(product.getId()).thenReturn(UUID.randomUUID());
    when(product.getName()).thenReturn("Product");
    when(product.getCategory()).thenReturn(category);
    when(category.getId()).thenReturn(UUID.randomUUID());
    when(category.getName()).thenReturn("Category");
  }

  @Test
  void createUsesPrincipalCatalogEligibilityAndClockWithoutChangingText() {
    when(catalog.requireReviewableProduct(product.getId())).thenReturn(product);
    when(users.requireEnabledAccount(owner.id())).thenReturn(author);
    when(reviews.saveAndFlush(any(Review.class))).thenAnswer(call -> call.getArgument(0));
    String text = "  Original\nText  ";
    var response = service.create(new ReviewCreateRequest(product.getId(), 2, null, text), owner);
    assertThat(response.authorName()).isEqualTo("Owner");
    assertThat(response.content()).isEqualTo(text);
    assertThat(response.createdAt()).isEqualTo(NOW);
    assertThat(response.updatedAt()).isEqualTo(NOW);
    assertThat(response.id()).isNotNull();
    assertThat(response.toString()).doesNotContain(text);
    verify(users).requireEnabledAccount(owner.id());
    verify(catalog).requireReviewableProduct(product.getId());
  }

  @Test
  void patchPreservesOmittedFieldsAndNeverTransfersIdentity() {
    Review review = existing();
    var patch = new ReviewPatchRequest();
    patch.setRating(4);
    var response = service.patch(review.getId(), patch, owner);
    assertThat(response.title()).isEqualTo("Original title");
    assertThat(response.content()).isEqualTo("Original content");
    assertThat(response.rating()).isEqualTo(4);
    assertThat(response.createdAt()).isEqualTo(NOW.minusSeconds(60));
    assertThat(response.updatedAt()).isEqualTo(NOW);
    assertThat(review.getUser()).isSameAs(author);
    assertThat(review.getProduct()).isSameAs(product);
    patch = new ReviewPatchRequest();
    patch.setTitle(null);
    assertThat(service.patch(review.getId(), patch, owner).title()).isNull();
  }

  @Test
  void onlyOwnerOrAdminCanModifyAndAdminDoesNotChangeAuthor() {
    Review review = existing();
    var other =
        new CurrentUser(UUID.randomUUID(), "other@example.test", "Other", Role.CUSTOMER, NOW);
    var patch = new ReviewPatchRequest();
    patch.setContent("Moderated content");
    assertThatThrownBy(() -> service.patch(review.getId(), patch, other))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.delete(review.getId(), other))
        .isInstanceOf(AccessDeniedException.class);
    verify(reviews, never()).flush();
    var admin = new CurrentUser(other.id(), other.email(), "Admin", Role.ADMIN, NOW);
    assertThat(service.patch(review.getId(), patch, admin).authorName()).isEqualTo("Owner");
    assertThat(review.getUser()).isSameAs(author);
  }

  @Test
  void emptyPatchIsRejectedAndSoftDeletePreservesOriginalData() {
    Review review = existing();
    assertThatThrownBy(() -> service.patch(review.getId(), new ReviewPatchRequest(), owner))
        .isInstanceOf(ApiProblemException.class)
        .extracting("code")
        .isEqualTo("VALIDATION_ERROR");
    service.delete(review.getId(), owner);
    assertThat(review.getDeletedAt()).isEqualTo(NOW);
    assertThat(review.getUpdatedAt()).isEqualTo(NOW);
    assertThat(review.getContent()).isEqualTo("Original content");
    assertThat(review.getCreatedAt()).isEqualTo(NOW.minusSeconds(60));
  }

  @Test
  void missingOrDeletedReviewIs404ForAllOperations() {
    UUID id = UUID.randomUUID();
    when(reviews.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.get(id))
        .isInstanceOf(ApiProblemException.class)
        .extracting("code")
        .isEqualTo("RESOURCE_NOT_FOUND");
    assertThatThrownBy(() -> service.patch(id, new ReviewPatchRequest(), owner))
        .isInstanceOf(ApiProblemException.class);
    assertThatThrownBy(() -> service.delete(id, owner)).isInstanceOf(ApiProblemException.class);
    verify(reviews, never()).flush();
  }

  private Review existing() {
    Review review =
        new Review(
            UUID.randomUUID(),
            author,
            product,
            2,
            "Original title",
            "Original content",
            NOW.minusSeconds(60));
    when(reviews.findByIdAndDeletedAtIsNull(review.getId())).thenReturn(Optional.of(review));
    return review;
  }
}
