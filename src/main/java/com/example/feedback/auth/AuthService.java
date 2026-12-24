package com.example.feedback.auth;

import com.example.feedback.user.AppUser;
import com.example.feedback.user.CurrentUser;
import com.example.feedback.user.UserService;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
  private final UserService users;
  private final PasswordEncoder passwords;
  private final TokenService tokens;
  private final String dummyHash;

  public AuthService(UserService users, PasswordEncoder passwords, TokenService tokens) {
    this.users = users;
    this.passwords = passwords;
    this.tokens = tokens;
    this.dummyHash = passwords.encode(UUID.randomUUID().toString());
  }

  public UserResponse register(RegisterRequest request) {
    // BCrypt runs outside the short write transaction.
    String hash = passwords.encode(request.password());
    try {
      return UserResponse.from(users.createCustomer(request.email(), hash, request.displayName()));
    } catch (DataIntegrityViolationException exception) {
      for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
        if (cause instanceof ConstraintViolationException violation
            && "uq_users_email".equals(violation.getConstraintName())) {
          throw new DuplicateEmailException();
        }
      }
      throw exception;
    }
  }

  public TokenResponse login(LoginRequest request) {
    AppUser user = users.findByEmail(request.email()).orElse(null);
    boolean matches =
        passwords.matches(request.password(), user == null ? dummyHash : user.getPasswordHash());
    if (user == null || !matches || !user.isEnabled()) {
      throw new BadCredentialsException("Authentication failed");
    }
    // Recheck account state in a new short transaction before issuing the token.
    return tokens.issue(users.requireEnabled(user.getId()));
  }

  public UserResponse me(CurrentUser principal) {
    return UserResponse.from(principal);
  }
}
