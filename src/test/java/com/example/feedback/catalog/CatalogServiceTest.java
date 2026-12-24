package com.example.feedback.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.feedback.user.CurrentUser;
import com.example.feedback.user.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

class CatalogServiceTest {
  private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
  private final CategoryRepository categories = mock(CategoryRepository.class);
  private final ProductRepository products = mock(ProductRepository.class);
  private final CatalogService service =
      new CatalogService(categories, products, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void serviceAlsoRejectsCustomerWritesBeforeAccessingPersistence() {
    var user = current(Role.CUSTOMER);
    UUID id = UUID.randomUUID();
    assertThatThrownBy(
            () -> service.createCategory(new CategoryCreateRequest("Name", "slug", null), user))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(
            () -> service.createProduct(new ProductCreateRequest(id, "SKU", "Name", null), user))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.patchCategory(id, new CategoryPatchRequest(), user))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.patchProduct(id, new ProductPatchRequest(), user))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.deactivateCategory(id, user))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.deactivateProduct(id, user))
        .isInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(categories, products);
  }

  @Test
  void serverTimestampsUseInjectedClockAndDeactivationDoesNotRewriteHistory() {
    when(categories.saveAndFlush(any(Category.class))).thenAnswer(call -> call.getArgument(0));
    var response =
        service.createCategory(
            new CategoryCreateRequest("Name", "slug", null), current(Role.ADMIN));
    assertThat(response.createdAt()).isEqualTo(NOW);
    assertThat(response.updatedAt()).isEqualTo(NOW);
    Category category = new Category(UUID.randomUUID(), "Name", "slug", null, NOW.minusSeconds(60));
    when(categories.findForUpdate(category.getId())).thenReturn(Optional.of(category));
    service.deactivateCategory(category.getId(), current(Role.ADMIN));
    assertThat(category.isActive()).isFalse();
    assertThat(category.getUpdatedAt()).isEqualTo(NOW);
    assertThat(category.getCreatedAt()).isEqualTo(NOW.minusSeconds(60));
    category.deactivate(NOW.plusSeconds(60));
    assertThat(category.getUpdatedAt()).isEqualTo(NOW);
  }

  private CurrentUser current(Role role) {
    return new CurrentUser(UUID.randomUUID(), "demo@example.test", "Demo", role, NOW);
  }
}
