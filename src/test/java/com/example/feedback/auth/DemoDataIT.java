package com.example.feedback.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.feedback.catalog.DemoCatalogSeed;
import com.example.feedback.review.DemoReviewSeed;
import com.example.feedback.user.DemoUserSeed;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(
    properties = {
      "app.demo.seed-enabled=true",
      "DEMO_ADMIN_EMAIL=admin-demo@example.test",
      "DEMO_ADMIN_PASSWORD=SyntheticAdmin-42!",
      "DEMO_CUSTOMER_PASSWORD=SyntheticCustomer-42!"
    })
@ActiveProfiles({"test", "dev"})
@Testcontainers
class DemoDataIT {
  @Container @ServiceConnection
  static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12");

  @Autowired JdbcTemplate jdbc;
  @Autowired DemoAdminBootstrap admin;
  @Autowired DemoDataBootstrap data;
  @Autowired PasswordEncoder passwords;

  @BeforeEach
  void cleanSeed() {
    jdbc.update("delete from reviews");
    jdbc.update("delete from products");
    jdbc.update("delete from categories");
    jdbc.update("delete from users");
    seed();
  }

  @Test
  void seededAfterFlywayWithDeterministicIdsAndEncodedEnvironmentPasswords() {
    assertThat(count("users")).isEqualTo(4);
    assertThat(count("categories")).isEqualTo(2);
    assertThat(count("products")).isEqualTo(3);
    assertThat(count("reviews")).isEqualTo(9);
    assertThat(count("flyway_schema_history")).isEqualTo(3);
    String hash =
        jdbc.queryForObject(
            "select password_hash from users where id=?", String.class, DemoUserSeed.id(1));
    assertThat(hash).isNotEqualTo("SyntheticCustomer-42!");
    assertThat(passwords.matches("SyntheticCustomer-42!", hash)).isTrue();
    assertThat(
            jdbc.queryForList(
                "select role from users where id<>? order by id",
                String.class,
                UUID.fromString("10000000-0000-0000-0000-000000000001")))
        .containsOnly("CUSTOMER");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from reviews where deleted_at is null", Integer.class))
        .isEqualTo(9);
    assertThat(
            jdbc.queryForObject("select count(*) from reviews where title is null", Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from reviews where created_at < now()-interval '30 days'",
                Integer.class))
        .isEqualTo(2);
  }

  @Test
  void restartIsIdempotentAndPreservesEveryExistingRowByteForByte() {
    var before = snapshot();
    seed();
    assertThat(snapshot()).isEqualTo(before);
  }

  @Test
  void restartPreservesEditsDeactivationDisabledAccountsAndSoftDeletion() {
    jdbc.update(
        "update users set display_name='Edited',password_hash='kept',enabled=false where id=?",
        DemoUserSeed.id(1));
    jdbc.update(
        "update categories set name='Edited category',active=false where id=?",
        DemoCatalogSeed.categoryId(1));
    jdbc.update(
        "update products set name='Edited product',active=false where id=?",
        DemoCatalogSeed.productId(3));
    jdbc.update(
        "update reviews set content='Edited content',rating=1,version=version+1 where id=?",
        DemoReviewSeed.id(2));
    jdbc.update(
        "update reviews set deleted_at=now(),version=version+1 where id=?", DemoReviewSeed.id(1));
    var before = snapshot();
    seed();
    assertThat(snapshot()).isEqualTo(before);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from reviews where deleted_at is null", Integer.class))
        .isEqualTo(8);
  }

  @Test
  void conflictingCustomerEmailIsNotPromotedOrUsedAsFixtureAuthor() {
    jdbc.update("delete from reviews");
    jdbc.update("delete from users where id=?", DemoUserSeed.id(1));
    UUID conflict = UUID.randomUUID();
    jdbc.update(
        """
        insert into users(id,email,password_hash,display_name,role,enabled,created_at,updated_at)
        values (?,'demo-customer-1@example.test','kept','Existing customer','CUSTOMER',true,now(),now())
        """,
        conflict);
    seed();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from users where id=?", Integer.class, DemoUserSeed.id(1)))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from reviews where user_id=?", Integer.class, conflict))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "select password_hash from users where id=?", String.class, conflict))
        .isEqualTo("kept");
    assertThat(count("reviews")).isEqualTo(6);
  }

  @Test
  void conflictingSlugOrSkuDoesNotOverwriteOrAttachUnrelatedCatalogRows() {
    jdbc.update("delete from reviews");
    jdbc.update("delete from products");
    jdbc.update("delete from categories");
    UUID otherCategory = UUID.randomUUID();
    jdbc.update(
        """
        insert into categories(id,name,slug,active,created_at,updated_at)
        values (?,'Existing category','demo-electronics',true,now(),now())
        """,
        otherCategory);
    seed();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from categories where id=?",
                Integer.class,
                DemoCatalogSeed.categoryId(1)))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "select name from categories where id=?", String.class, otherCategory))
        .isEqualTo("Existing category");
    assertThat(count("products")).isEqualTo(1);
    assertThat(count("reviews")).isEqualTo(3);
    jdbc.update("delete from reviews");
    jdbc.update("delete from products");
    jdbc.update(
        """
        insert into products(id,category_id,sku,name,active,created_at,updated_at)
        values (?,?,'DEMO-SKU-3','Existing product',true,now(),now())
        """,
        UUID.randomUUID(),
        DemoCatalogSeed.categoryId(2));
    seed();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from products where id=?",
                Integer.class,
                DemoCatalogSeed.productId(3)))
        .isZero();
    assertThat(count("reviews")).isZero();
  }

  private int count(String table) {
    return jdbc.queryForObject("select count(*) from " + table, Integer.class);
  }

  private List<List<java.util.Map<String, Object>>> snapshot() {
    return List.of(
        jdbc.queryForList("select * from users order by id"),
        jdbc.queryForList("select * from categories order by id"),
        jdbc.queryForList("select * from products order by id"),
        jdbc.queryForList("select * from reviews order by id"));
  }

  private void seed() {
    admin.run(new DefaultApplicationArguments());
    data.run(new DefaultApplicationArguments());
  }
}
