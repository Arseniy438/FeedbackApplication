package com.example.feedback.auth;

import com.example.feedback.user.UserService;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
    @NotBlank @Email @Size(max = 320) String email,
    @NotBlank @ValidPassword String password,
    @NotBlank @Size(max = 150) String displayName) {
  public RegisterRequest {
    email = UserService.canonicalEmail(email);
  }

  @Override
  public String toString() {
    return "RegisterRequest[redacted]";
  }
}
