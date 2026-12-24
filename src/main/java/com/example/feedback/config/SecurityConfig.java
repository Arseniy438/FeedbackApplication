package com.example.feedback.config;

import com.example.feedback.auth.DatabaseJwtAuthenticationConverter;
import com.example.feedback.common.ApiErrorWriter;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

@Configuration(proxyBeanMethods = false)
public class SecurityConfig {
  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      ApiErrorWriter errors,
      Environment environment,
      DatabaseJwtAuthenticationConverter authenticationConverter)
      throws Exception {
    AuthenticationEntryPoint unauthorized =
        (request, response, exception) -> {
          response.setHeader("WWW-Authenticate", "Bearer");
          errors.write(
              request,
              response,
              HttpStatus.UNAUTHORIZED,
              "AUTHENTICATION_FAILED",
              "Authentication failed");
        };
    AccessDeniedHandler forbidden =
        (request, response, exception) ->
            errors.write(
                request, response, HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Access is denied");
    DefaultBearerTokenResolver bearerTokens = new DefaultBearerTokenResolver();
    bearerTokens.setAllowFormEncodedBodyParameter(false);
    bearerTokens.setAllowUriQueryParameter(false);
    http.sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .requestCache(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        // Authentication is exclusively Authorization: Bearer, never cookies.
        .csrf(csrf -> csrf.ignoringRequestMatchers("/api/v1/**"))
        .exceptionHandling(
            exceptions ->
                exceptions.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
        .oauth2ResourceServer(
            resourceServer ->
                resourceServer
                    .bearerTokenResolver(bearerTokens)
                    .authenticationEntryPoint(unauthorized)
                    .accessDeniedHandler(forbidden)
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(authenticationConverter)))
        .authorizeHttpRequests(
            authorize -> {
              authorize
                  .dispatcherTypeMatchers(DispatcherType.ERROR)
                  .permitAll()
                  .requestMatchers(HttpMethod.GET, "/actuator/health")
                  .permitAll()
                  .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login")
                  .permitAll()
                  .requestMatchers(HttpMethod.GET, "/api/v1/auth/me")
                  .hasAnyRole("CUSTOMER", "ADMIN")
                  .requestMatchers(HttpMethod.GET, "/api/v1/reviews/export")
                  .hasRole("ADMIN")
                  .requestMatchers("/api/v1/reviews/export")
                  .denyAll()
                  .requestMatchers(HttpMethod.GET, "/api/v1/reviews", "/api/v1/reviews/*")
                  .hasAnyRole("CUSTOMER", "ADMIN")
                  .requestMatchers(HttpMethod.POST, "/api/v1/reviews")
                  .hasAnyRole("CUSTOMER", "ADMIN")
                  .requestMatchers(HttpMethod.PATCH, "/api/v1/reviews/*")
                  .hasAnyRole("CUSTOMER", "ADMIN")
                  .requestMatchers(HttpMethod.DELETE, "/api/v1/reviews/*")
                  .hasAnyRole("CUSTOMER", "ADMIN")
                  .requestMatchers(
                      HttpMethod.GET,
                      "/api/v1/categories",
                      "/api/v1/categories/*",
                      "/api/v1/products",
                      "/api/v1/products/*")
                  .hasAnyRole("CUSTOMER", "ADMIN")
                  .requestMatchers(HttpMethod.POST, "/api/v1/categories", "/api/v1/products")
                  .hasRole("ADMIN")
                  .requestMatchers(HttpMethod.PATCH, "/api/v1/categories/*", "/api/v1/products/*")
                  .hasRole("ADMIN")
                  .requestMatchers(HttpMethod.DELETE, "/api/v1/categories/*", "/api/v1/products/*")
                  .hasRole("ADMIN");
              if (environment.acceptsProfiles(Profiles.of("dev & !prod"))) {
                authorize
                    .requestMatchers(
                        HttpMethod.GET,
                        "/v3/api-docs",
                        "/v3/api-docs/**",
                        "/v3/api-docs.yaml",
                        "/swagger-ui.html",
                        "/swagger-ui/**")
                    .permitAll();
              }
              // Future feature routes remain closed until their authorization is implemented.
              authorize.anyRequest().denyAll();
            });
    return http.build();
  }
}
