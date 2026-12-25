package com.example.feedback.auth;

import com.example.feedback.catalog.DemoCatalogSeed;
import com.example.feedback.review.DemoReviewSeed;
import com.example.feedback.user.DemoUserSeed;
import jakarta.validation.Validator;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Order(1)
@Profile("dev & !prod")
@ConditionalOnProperty(name = "app.demo.seed-enabled", havingValue = "true")
public class DemoDataBootstrap implements ApplicationRunner {
  private final Environment environment;
  private final Validator validator;
  private final PasswordEncoder passwords;
  private final DemoUserSeed users;
  private final DemoCatalogSeed catalog;
  private final DemoReviewSeed reviews;

  public DemoDataBootstrap(
      Environment environment,
      Validator validator,
      PasswordEncoder passwords,
      DemoUserSeed users,
      DemoCatalogSeed catalog,
      DemoReviewSeed reviews) {
    this.environment = environment;
    this.validator = validator;
    this.passwords = passwords;
    this.users = users;
    this.catalog = catalog;
    this.reviews = reviews;
  }

  @Override
  public void run(ApplicationArguments args) {
    var request =
        new RegisterRequest(
            "demo-customer-1@example.test",
            environment.getRequiredProperty("DEMO_CUSTOMER_PASSWORD"),
            "Demo Customer 1");
    if (!validator.validate(request).isEmpty()) {
      throw new IllegalStateException("Invalid demo customer configuration");
    }
    // BCrypt is outside every seed transaction. Restart never changes stored hashes.
    var authors = users.provision(passwords.encode(request.password()));
    var products = catalog.provision();
    reviews.provision(authors, products);
  }
}
