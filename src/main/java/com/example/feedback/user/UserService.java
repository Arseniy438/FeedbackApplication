package com.example.feedback.user;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {
  private final UserRepository users;
  private final Clock clock;

  public UserService(UserRepository users, Clock clock) {
    this.users = users;
    this.clock = clock;
  }

  public static String canonicalEmail(String email) {
    return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
  }

  @Transactional(readOnly = true)
  public Optional<AppUser> findByEmail(String email) {
    return users.findByEmail(canonicalEmail(email));
  }

  @Transactional(readOnly = true)
  public CurrentUser requireEnabled(UUID id) {
    return CurrentUser.from(enabledAccount(id));
  }

  @Transactional(readOnly = true)
  public AppUser requireEnabledAccount(UUID id) {
    return enabledAccount(id);
  }

  private AppUser enabledAccount(UUID id) {
    AppUser user =
        users
            .findById(id)
            .filter(AppUser::isEnabled)
            .orElseThrow(() -> new BadCredentialsException("Authentication failed"));
    return user;
  }

  @Transactional
  public CurrentUser createCustomer(String email, String passwordHash, String displayName) {
    return CurrentUser.from(
        users.saveAndFlush(
            new AppUser(
                UUID.randomUUID(),
                canonicalEmail(email),
                passwordHash,
                displayName,
                Role.CUSTOMER,
                clock.instant().truncatedTo(ChronoUnit.MICROS))));
  }

  @Transactional
  public void provisionDemoAdmin(String email, String passwordHash) {
    String canonical = canonicalEmail(email);
    if (users.findByEmail(canonical).isPresent()) {
      return; // Never promote, re-enable or overwrite an existing account.
    }
    users.saveAndFlush(
        new AppUser(
            UUID.fromString("10000000-0000-0000-0000-000000000001"),
            canonical,
            passwordHash,
            "Demo Administrator",
            Role.ADMIN,
            clock.instant().truncatedTo(ChronoUnit.MICROS)));
  }
}
