package com.example.feedback.catalog;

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
class CatalogMigrationIT {
  @Container
  static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12");

  @Test
  void upgradesExistingV1WithoutChangingUserDataOrItsMigrationChecksum() {
    Flyway v1 =
        Flyway.configure()
            .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
            .target("1")
            .load();
    assertThat(v1.migrate().migrationsExecuted).isEqualTo(1);
    JdbcTemplate jdbc =
        new JdbcTemplate(
            new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
    UUID user = UUID.randomUUID();
    jdbc.update(
        "insert into users(id,email,password_hash,display_name,role,enabled,created_at,updated_at) "
            + "values (?, 'migration@example.test', 'synthetic-fixture-only', 'Existing User', 'CUSTOMER', true, now(), now())",
        user);
    Integer checksum =
        jdbc.queryForObject(
            "select checksum from flyway_schema_history where version='1'", Integer.class);
    Flyway latest =
        Flyway.configure()
            .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
            .load();
    assertThat(latest.migrate().migrationsExecuted).isEqualTo(2);
    latest.validate();
    assertThat(latest.info().current().getVersion().getVersion()).isEqualTo("3");
    assertThat(
            jdbc.queryForObject("select display_name from users where id = ?", String.class, user))
        .isEqualTo("Existing User");
    assertThat(
            jdbc.queryForObject(
                "select checksum from flyway_schema_history where version='1'", Integer.class))
        .isEqualTo(checksum);
    assertThat(
            jdbc.queryForList(
                "select tablename from pg_tables where schemaname='public'", String.class))
        .containsExactlyInAnyOrder(
            "flyway_schema_history", "users", "categories", "products", "reviews");
    assertThat(latest.migrate().migrationsExecuted).isZero();
  }
}
