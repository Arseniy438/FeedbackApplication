package com.example.feedback.auth;

import com.example.feedback.user.CurrentUser;
import com.example.feedback.user.Role;
import java.time.Instant;
import java.util.UUID;

public record UserResponse(
    UUID id, String email, String displayName, Role role, Instant createdAt) {
  public static UserResponse from(CurrentUser user) {
    return new UserResponse(
        user.id(), user.email(), user.displayName(), user.role(), user.createdAt());
  }
}
