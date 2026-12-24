package com.example.feedback.review;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class ReviewMigrationIT {
  @Container
  static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12");

  @Test
  void upgradesV2AndRetainsUsersCatalogAndAppliedMigrationChecksums() {
    Flyway previous =
        Flyway.configure()
            .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
            .target("2")
            .load();
    assertThat(previous.migrate().migrationsExecuted).isEqualTo(2);
    JdbcTemplate jdbc =
        new JdbcTemplate(
            new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
    UUID user = UUID.randomUUID();
    UUID category = UUID.randomUUID();
    UUID product = UUID.randomUUID();
    jdbc.update(
        "insert into users(id,email,password_hash,display_name,role,enabled,created_at,updated_at) "
            + "values (?, 'migration@example.test', 'synthetic-fixture', 'Existing author', 'CUSTOMER', true, now(), now())",
        user);
    jdbc.update(
        "insert into categories(id,name,slug,created_at,updated_at) values (?, 'Existing category','existing',now(),now())",
        category);
    jdbc.update(
        "insert into products(id,category_id,sku,name,created_at,updated_at) values (?,?,'EXISTING','Existing product',now(),now())",
        product,
        category);
    var checksums =
        jdbc.queryForList(
            "select version,checksum from flyway_schema_history order by installed_rank");
    Flyway latest =
        Flyway.configure()
            .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
            .load();
    assertThat(latest.migrate().migrationsExecuted).isEqualTo(1);
    latest.validate();
    assertThat(latest.info().current().getVersion().getVersion()).isEqualTo("3");
    assertThat(
            jdbc.queryForList(
                "select version,checksum from flyway_schema_history where version in ('1','2') order by installed_rank"))
        .isEqualTo(checksums);
    assertThat(jdbc.queryForObject("select display_name from users where id=?", String.class, user))
        .isEqualTo("Existing author");
    assertThat(
            jdbc.queryForObject("select name from categories where id=?", String.class, category))
        .isEqualTo("Existing category");
    assertThat(jdbc.queryForObject("select name from products where id=?", String.class, product))
        .isEqualTo("Existing product");
    assertThat(jdbc.queryForObject("select count(*) from reviews", Long.class)).isZero();
    assertThat(
            jdbc.queryForList(
                "select tablename from pg_tables where schemaname='public'", String.class))
        .containsExactlyInAnyOrder(
            "flyway_schema_history", "users", "categories", "products", "reviews");
    assertThat(latest.migrate().migrationsExecuted).isZero();
  }
}
