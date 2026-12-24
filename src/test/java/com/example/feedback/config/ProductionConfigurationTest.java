package com.example.feedback.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;

class ProductionConfigurationTest {
  @Test
  void productionDisablesDocumentationAndRetainsSafeDatabaseSettings() {
    new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withPropertyValues("spring.profiles.active=dev,prod")
        .withUserConfiguration(OpenApiConfig.class)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context).doesNotHaveBean(io.swagger.v3.oas.models.OpenAPI.class);
              Environment environment = context.getEnvironment();
              assertThat(environment.getProperty("springdoc.api-docs.enabled")).isEqualTo("false");
              assertThat(environment.getProperty("springdoc.swagger-ui.enabled"))
                  .isEqualTo("false");
              assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto"))
                  .isEqualTo("validate");
              assertThat(environment.getProperty("spring.jpa.open-in-view")).isEqualTo("false");
              assertThat(environment.getProperty("spring.flyway.clean-disabled")).isEqualTo("true");
              assertThat(environment.getProperty("management.endpoints.web.exposure.include"))
                  .isEqualTo("health");
            });
  }
}
