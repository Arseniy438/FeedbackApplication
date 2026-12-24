package com.example.feedback.catalog;

import com.example.feedback.common.ApiProblemException;
import com.example.feedback.common.PageResponse;
import com.example.feedback.user.CurrentUser;
import com.example.feedback.user.Role;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CatalogService {
  private final CategoryRepository categories;
  private final ProductRepository products;
  private final Clock clock;

  public CatalogService(CategoryRepository categories, ProductRepository products, Clock clock) {
    this.categories = categories;
    this.products = products;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public PageResponse<CategoryResponse> categories(CatalogListQuery query, CurrentUser user) {
    Boolean active = visibleActive(query.active(), user);
    Specification<Category> specification =
        (root, criteria, builder) -> {
          List<Predicate> filters = new ArrayList<>();
          if (active != null) {
            filters.add(builder.equal(root.get("active"), active));
          }
          if (query.search() != null) {
            String pattern = CatalogText.likePattern(query.search());
            filters.add(
                builder.or(
                    builder.like(builder.lower(root.get("name")), pattern, '\\'),
                    builder.like(builder.lower(root.get("slug")), pattern, '\\')));
          }
          return builder.and(filters.toArray(Predicate[]::new));
        };
    // Hibernate's first-result offset is an int. Very large legal pages are empty,
    // but must still report the real count instead of overflowing or returning 500.
    var result =
        query.pageable().getOffset() > Integer.MAX_VALUE
            ? new PageImpl<Category>(List.of(), query.pageable(), categories.count(specification))
            : categories.findAll(specification, query.pageable());
    return PageResponse.from(result.map(CategoryResponse::from));
  }

  @Transactional(readOnly = true)
  public PageResponse<ProductResponse> products(CatalogListQuery query, CurrentUser user) {
    Boolean active = visibleActive(query.active(), user);
    Specification<Product> specification =
        (root, criteria, builder) -> {
          List<Predicate> filters = new ArrayList<>();
          if (active != null) {
            Predicate effective =
                builder.and(
                    builder.isTrue(root.get("active")),
                    builder.isTrue(root.join("category").get("active")));
            filters.add(active ? effective : builder.not(effective));
          }
          if (query.categoryId() != null) {
            filters.add(builder.equal(root.get("category").get("id"), query.categoryId()));
          }
          if (query.search() != null) {
            String pattern = CatalogText.likePattern(query.search());
            filters.add(
                builder.or(
                    builder.like(builder.lower(root.get("name")), pattern, '\\'),
                    builder.like(builder.lower(root.get("sku")), pattern, '\\')));
          }
          return builder.and(filters.toArray(Predicate[]::new));
        };
    var result =
        query.pageable().getOffset() > Integer.MAX_VALUE
            ? new PageImpl<Product>(List.of(), query.pageable(), products.count(specification))
            : products.findAll(specification, query.pageable());
    return PageResponse.from(result.map(ProductResponse::from));
  }

  @Transactional(readOnly = true)
  public CategoryResponse category(UUID id, CurrentUser user) {
    Category category =
        categories
            .findById(id)
            .orElseThrow(() -> ApiProblemException.notFound("Category not found"));
    if (user.role() != Role.ADMIN && !category.isActive()) {
      throw ApiProblemException.notFound("Category not found");
    }
    return CategoryResponse.from(category);
  }

  @Transactional(readOnly = true)
  public ProductResponse product(UUID id, CurrentUser user) {
    Product product =
        products.findById(id).orElseThrow(() -> ApiProblemException.notFound("Product not found"));
    if (user.role() != Role.ADMIN && !product.isEffectiveActive()) {
      throw ApiProblemException.notFound("Product not found");
    }
    return ProductResponse.from(product);
  }

  @Transactional
  public CategoryResponse createCategory(CategoryCreateRequest request, CurrentUser user) {
    requireAdmin(user);
    return CategoryResponse.from(
        categories.saveAndFlush(
            new Category(
                UUID.randomUUID(), request.name(), request.slug(), request.description(), now())));
  }

  @Transactional
  public ProductResponse createProduct(ProductCreateRequest request, CurrentUser user) {
    requireAdmin(user);
    Category category = categoryForProduct(request.categoryId());
    requireActiveCategory(category);
    return ProductResponse.from(
        products.saveAndFlush(
            new Product(
                UUID.randomUUID(),
                category,
                request.sku(),
                request.name(),
                request.description(),
                now())));
  }

  @Transactional
  public CategoryResponse patchCategory(UUID id, CategoryPatchRequest request, CurrentUser user) {
    requireAdmin(user);
    if (request.empty()) {
      throw ApiProblemException.emptyPatch();
    }
    Category category =
        categories
            .findForUpdate(id)
            .orElseThrow(() -> ApiProblemException.notFound("Category not found"));
    category.update(
        request.getName() == null ? category.getName() : request.getName(),
        request.getSlug() == null ? category.getSlug() : request.getSlug(),
        request.hasDescription() ? request.getDescription() : category.getDescription(),
        request.getActive() == null ? category.isActive() : request.getActive(),
        now());
    categories.flush();
    return CategoryResponse.from(category);
  }

  @Transactional
  public ProductResponse patchProduct(UUID id, ProductPatchRequest request, CurrentUser user) {
    requireAdmin(user);
    if (request.empty()) {
      throw ApiProblemException.emptyPatch();
    }
    Product product =
        products
            .findForUpdate(id)
            .orElseThrow(() -> ApiProblemException.notFound("Product not found"));
    Category category =
        categoryForProduct(
            request.getCategoryId() == null
                ? product.getCategory().getId()
                : request.getCategoryId());
    if (Boolean.TRUE.equals(request.getActive())) {
      requireActiveCategory(category);
    }
    product.update(
        category,
        request.getSku() == null ? product.getSku() : request.getSku(),
        request.getName() == null ? product.getName() : request.getName(),
        request.hasDescription() ? request.getDescription() : product.getDescription(),
        request.getActive() == null ? product.isActive() : request.getActive(),
        now());
    products.flush();
    return ProductResponse.from(product);
  }

  @Transactional
  public void deactivateCategory(UUID id, CurrentUser user) {
    requireAdmin(user);
    categories
        .findForUpdate(id)
        .orElseThrow(() -> ApiProblemException.notFound("Category not found"))
        .deactivate(now());
  }

  @Transactional
  public void deactivateProduct(UUID id, CurrentUser user) {
    requireAdmin(user);
    products
        .findForUpdate(id)
        .orElseThrow(() -> ApiProblemException.notFound("Product not found"))
        .deactivate(now());
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public Product requireReviewableProduct(UUID id) {
    Product product =
        products
            .findForReview(id)
            .orElseThrow(() -> ApiProblemException.notFound("Product not found"));
    Category category = categoryForProduct(product.getCategory().getId());
    requireActiveCategory(category);
    if (!product.isActive()) {
      throw new ApiProblemException(
          HttpStatus.UNPROCESSABLE_ENTITY, "INACTIVE_PRODUCT", "An active product is required");
    }
    return product;
  }

  private Category categoryForProduct(UUID id) {
    // Shared parent lock serializes active checks with category mutations.
    // Product writes lock only their product and one target parent, never other products.
    return categories
        .findForProduct(id)
        .orElseThrow(() -> ApiProblemException.notFound("Category not found"));
  }

  private static void requireActiveCategory(Category category) {
    if (!category.isActive()) {
      throw new ApiProblemException(
          HttpStatus.UNPROCESSABLE_ENTITY, "INACTIVE_PRODUCT", "An active category is required");
    }
  }

  private static Boolean visibleActive(Boolean requested, CurrentUser user) {
    if (user.role() == Role.ADMIN) {
      return requested;
    }
    if (Boolean.FALSE.equals(requested)) {
      throw new AccessDeniedException("Access is denied");
    }
    return true;
  }

  private static void requireAdmin(CurrentUser user) {
    if (user.role() != Role.ADMIN) {
      throw new AccessDeniedException("Access is denied");
    }
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }
}
