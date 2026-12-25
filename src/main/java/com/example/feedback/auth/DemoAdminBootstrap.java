package com.example.feedback.auth;

import com.example.feedback.user.UserService;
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
@Order(0)
@Profile("dev & !prod")
@ConditionalOnProperty(name = "app.demo.seed-enabled", havingValue = "true")
public class DemoAdminBootstrap implements ApplicationRunner {
  private final Environment environment;
  private final Validator validator;
  private final UserService users;
  private final PasswordEncoder passwords;

  public DemoAdminBootstrap(
      Environment environment, Validator validator, UserService users, PasswordEncoder passwords) {
    this.environment = environment;
    this.validator = validator;
    this.users = users;
    this.passwords = passwords;
  }

  @Override
  public void run(ApplicationArguments args) {
    var request =
        new RegisterRequest(
            environment.getRequiredProperty("DEMO_ADMIN_EMAIL"),
            environment.getRequiredProperty("DEMO_ADMIN_PASSWORD"),
            "Demo Administrator");
    if (!validator.validate(request).isEmpty()) {
      throw new IllegalStateException("Invalid demo administrator configuration");
    }
    if (users.findByEmail(request.email()).isEmpty()) {
      users.provisionDemoAdmin(request.email(), passwords.encode(request.password()));
    }
  }
}
