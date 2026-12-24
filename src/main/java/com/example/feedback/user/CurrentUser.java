package com.example.feedback.user;

import java.security.Principal;
import java.time.Instant;
import java.util.UUID;

public record CurrentUser(UUID id, String email, String displayName, Role role, Instant createdAt)
    implements Principal {
  public static CurrentUser from(AppUser user) {
    return new CurrentUser(
        user.getId(), user.getEmail(), user.getDisplayName(), user.getRole(), user.getCreatedAt());
  }

  @Override
  public String getName() {
    return id.toString();
  }

  @Override
  public String toString() {
    return "CurrentUser[redacted]";
  }
}
