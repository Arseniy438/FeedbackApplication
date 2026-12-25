package com.example.feedback.review;

import com.example.feedback.catalog.DemoCatalogSeed;
import com.example.feedback.user.DemoUserSeed;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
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
public class DemoReviewSeed {
  private final JdbcTemplate jdbc;
  private final Clock clock;

  public DemoReviewSeed(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  public static UUID id(int number) {
    return UUID.fromString("40000000-0000-0000-0000-%012d".formatted(number));
  }

  @Transactional
  public void provision(Set<UUID> authors, Set<UUID> products) {
    String[] titles = {
      "Battery issues",
      "Clear sound",
      "Easy setup",
      null,
      "Comfortable fit",
      "Slow delivery",
      "Reliable phone",
      "Connection drops",
      "Good coffee"
    };
    String[] content = {
      "The battery drains too quickly during ordinary use.",
      "The sound is clear and the controls are easy to use.",
      "Setup was simple. The first cup tasted great.",
      "The screen is bright, but the battery needs charging twice a day.",
      "Comfortable for long calls, with clear audio.",
      "The package arrived late, and the lid was cracked.",
      "The phone has worked reliably for several weeks.",
      "Bluetooth disconnects during calls. Please improve the connection.",
      "Good coffee, easy cleaning.\nSynthetic sample: café, 中文."
    };
    int[] ratings = {2, 5, 4, 2, 4, 1, 5, 2, 4};
    int[] daysAgo = {1, 3, 5, 8, 12, 20, 25, 35, 45};
    for (int index = 0; index < titles.length; index++) {
      UUID author = DemoUserSeed.id(index / 3 + 1);
      UUID product = DemoCatalogSeed.productId(index % 3 + 1);
      if (!authors.contains(author) || !products.contains(product)) {
        continue;
      }
      var timestamp = Timestamp.from(clock.instant().minus(daysAgo[index], ChronoUnit.DAYS));
      // PK and live-review conflicts both skip; no resurrection or overwrite after edits/deletes.
      jdbc.update(
          """
          INSERT INTO reviews (id,user_id,product_id,rating,title,content,created_at,updated_at,version)
          VALUES (?,?,?,?,?,?,?,?,0) ON CONFLICT DO NOTHING
          """,
          id(index + 1),
          author,
          product,
          ratings[index],
          titles[index],
          content[index],
          timestamp,
          timestamp);
    }
  }
}
