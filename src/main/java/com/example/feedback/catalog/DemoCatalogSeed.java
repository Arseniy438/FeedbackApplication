package com.example.feedback.catalog;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("dev & !prod")
@ConditionalOnProperty(name = "app.demo.seed-enabled", havingValue = "true")
public class DemoCatalogSeed {
  private final JdbcTemplate jdbc;
  private final Clock clock;

  public DemoCatalogSeed(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  public static UUID categoryId(int number) {
    return UUID.fromString("20000000-0000-0000-0000-%012d".formatted(number));
  }

  public static UUID productId(int number) {
    return UUID.fromString("30000000-0000-0000-0000-%012d".formatted(number));
  }

  @Transactional
  public Set<UUID> provision() {
    var now = Timestamp.from(clock.instant());
    String[] categoryNames = {"Demo Electronics", "Demo Home"};
    String[] slugs = {"demo-electronics", "demo-home"};
    for (int index = 0; index < categoryNames.length; index++) {
      jdbc.update(
          """
          INSERT INTO categories (id,name,slug,description,active,created_at,updated_at)
          VALUES (?,?,?,'Synthetic demo category',true,?,?) ON CONFLICT DO NOTHING
          """,
          categoryId(index + 1),
          categoryNames[index],
          slugs[index],
          now,
          now);
    }
    String[] names = {"Demo Smartphone X", "Demo Headphones", "Demo Coffee Maker"};
    var available = new HashSet<UUID>();
    for (int index = 0; index < names.length; index++) {
      int category = index == 2 ? 2 : 1;
      jdbc.update(
          """
          INSERT INTO products (id,category_id,sku,name,description,active,created_at,updated_at)
          SELECT ?,?,?,?,'Synthetic demo product',true,?,?
          WHERE EXISTS (SELECT 1 FROM categories WHERE id=? AND slug=? AND active)
          ON CONFLICT DO NOTHING
          """,
          productId(index + 1),
          categoryId(category),
          "DEMO-SKU-" + (index + 1),
          names[index],
          now,
          now,
          categoryId(category),
          slugs[category - 1]);
      if (Boolean.TRUE.equals(
          jdbc.queryForObject(
              """
          SELECT EXISTS (SELECT 1 FROM products p JOIN categories c ON c.id=p.category_id
          WHERE p.id=? AND p.active AND c.active)
          """,
              Boolean.class,
              productId(index + 1)))) {
        available.add(productId(index + 1));
      }
    }
    return Set.copyOf(available);
  }
}
