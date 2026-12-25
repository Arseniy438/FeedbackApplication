package com.example.feedback.user;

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
public class DemoUserSeed {
  private final JdbcTemplate jdbc;
  private final Clock clock;

  public DemoUserSeed(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  public static UUID id(int number) {
    return UUID.fromString("10000000-0000-0000-0000-%012d".formatted(100 + number));
  }

  @Transactional
  public Set<UUID> provision(String passwordHash) {
    var available = new HashSet<UUID>();
    var now = Timestamp.from(clock.instant());
    for (int number = 1; number <= 3; number++) {
      String email = "demo-customer-" + number + "@example.test";
      jdbc.update(
          """
          INSERT INTO users (id,email,password_hash,display_name,role,enabled,created_at,updated_at)
          VALUES (?,?,?,?,'CUSTOMER',true,?,?) ON CONFLICT DO NOTHING
          """,
          id(number),
          email,
          passwordHash,
          "Demo Customer " + number,
          now,
          now);
      // Never attach fixture reviews to a conflicting identity or a disabled/promoted account.
      if (Boolean.TRUE.equals(
          jdbc.queryForObject(
              """
          SELECT EXISTS (SELECT 1 FROM users WHERE id=? AND email=? AND role='CUSTOMER' AND enabled)
          """,
              Boolean.class,
              id(number),
              email))) {
        available.add(id(number));
      }
    }
    return Set.copyOf(available);
  }
}
