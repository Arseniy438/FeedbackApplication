package com.example.feedback.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.example.feedback.catalog.DemoCatalogSeed;
import com.example.feedback.review.DemoReviewSeed;
import com.example.feedback.user.DemoUserSeed;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.Clock;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;

class DemoDataBootstrapTest {
  @Test
  void allFixtureBeansRequireDevWithoutProdAndExplicitOptIn() {
    var runner =
        new ApplicationContextRunner()
            .withBean(Environment.class, MockEnvironment::new)
            .withBean(Validator.class, () -> mock(Validator.class))
            .withBean(PasswordEncoder.class, () -> mock(PasswordEncoder.class))
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withBean(Clock.class, Clock::systemUTC)
            .withUserConfiguration(
                DemoDataBootstrap.class,
                DemoUserSeed.class,
                DemoCatalogSeed.class,
                DemoReviewSeed.class);
    for (String profile : new String[] {"", "test", "prod", "dev,prod", "prod,dev", "dev"}) {
      for (boolean enabled : new boolean[] {false, true}) {
        runner
            .withInitializer(
                context ->
                    context
                        .getEnvironment()
                        .setActiveProfiles(profile.isEmpty() ? new String[0] : profile.split(",")))
            .withPropertyValues("app.demo.seed-enabled=" + enabled)
            .run(
                context -> {
                  assertThat(context).hasNotFailed();
                  boolean expected = profile.equals("dev") && enabled;
                  assertThat(context.containsBean("demoDataBootstrap")).isEqualTo(expected);
                  assertThat(context.getBeansOfType(DemoUserSeed.class)).hasSize(expected ? 1 : 0);
                  assertThat(context.getBeansOfType(DemoCatalogSeed.class))
                      .hasSize(expected ? 1 : 0);
                  assertThat(context.getBeansOfType(DemoReviewSeed.class))
                      .hasSize(expected ? 1 : 0);
                });
      }
    }
  }

  @Test
  void invalidOrMissingCustomerPasswordFailsWithoutAnySeedWrite() {
    var users = mock(DemoUserSeed.class);
    var catalog = mock(DemoCatalogSeed.class);
    var reviews = mock(DemoReviewSeed.class);
    var encoder = mock(PasswordEncoder.class);
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      for (String password : new String[] {"", "short", "x".repeat(73)}) {
        var environment = new MockEnvironment().withProperty("DEMO_CUSTOMER_PASSWORD", password);
        var bootstrap =
            new DemoDataBootstrap(
                environment, factory.getValidator(), encoder, users, catalog, reviews);
        assertThatThrownBy(() -> bootstrap.run(new DefaultApplicationArguments()))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Invalid demo customer configuration");
      }
      var bootstrap =
          new DemoDataBootstrap(
              new MockEnvironment(), factory.getValidator(), encoder, users, catalog, reviews);
      assertThatThrownBy(() -> bootstrap.run(new DefaultApplicationArguments()))
          .isInstanceOf(IllegalStateException.class);
      verifyNoInteractions(users, catalog, reviews, encoder);
    }
  }

  @Test
  void hashesBeforeSeedTransactionsAndPassesOnlyAvailableIdentities() {
    var users = mock(DemoUserSeed.class);
    var catalog = mock(DemoCatalogSeed.class);
    var reviews = mock(DemoReviewSeed.class);
    var encoder = mock(PasswordEncoder.class);
    String password = "SyntheticCustomer-42!";
    when(encoder.encode(password)).thenReturn("encoded");
    var authors = Set.of(DemoUserSeed.id(1));
    var products = Set.of(DemoCatalogSeed.productId(1));
    when(users.provision("encoded")).thenReturn(authors);
    when(catalog.provision()).thenReturn(products);
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var bootstrap =
          new DemoDataBootstrap(
              new MockEnvironment().withProperty("DEMO_CUSTOMER_PASSWORD", password),
              factory.getValidator(),
              encoder,
              users,
              catalog,
              reviews);
      bootstrap.run(new DefaultApplicationArguments());
      var order = inOrder(encoder, users, catalog, reviews);
      order.verify(encoder).encode(password);
      order.verify(users).provision("encoded");
      order.verify(catalog).provision();
      order.verify(reviews).provision(authors, products);
    }
  }
}
