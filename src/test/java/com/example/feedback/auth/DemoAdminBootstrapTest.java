package com.example.feedback.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.example.feedback.user.UserService;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.password.PasswordEncoder;

class DemoAdminBootstrapTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withBean(UserService.class, () -> mock(UserService.class))
          .withBean(Validator.class, () -> mock(Validator.class))
          .withBean(PasswordEncoder.class, () -> mock(PasswordEncoder.class))
          .withUserConfiguration(DemoAdminBootstrap.class);

  @Test
  void requiresBothDevProfileAndExplicitOptInAndNeverRunsInProd() {
    check(new String[] {}, true, false);
    check(new String[] {"prod"}, true, false);
    check(new String[] {"dev", "prod"}, true, false);
    check(new String[] {"prod", "dev"}, true, false);
    check(new String[] {"dev"}, false, false);
    check(new String[] {"dev"}, true, true);
  }

  private void check(String[] profiles, boolean enabled, boolean expected) {
    runner
        .withInitializer(context -> context.getEnvironment().setActiveProfiles(profiles))
        .withPropertyValues("app.demo.seed-enabled=" + enabled)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context.containsBean("demoAdminBootstrap")).isEqualTo(expected);
            });
  }
}
