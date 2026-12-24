package com.example.feedback.auth;

import com.example.feedback.user.CurrentUser;
import com.example.feedback.user.UserService;
import java.util.List;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class DatabaseJwtAuthenticationConverter
    implements Converter<Jwt, AbstractAuthenticationToken> {
  private final UserService users;

  public DatabaseJwtAuthenticationConverter(UserService users) {
    this.users = users;
  }

  @Override
  public AbstractAuthenticationToken convert(Jwt jwt) {
    CurrentUser user = users.requireEnabled(UUID.fromString(jwt.getSubject()));
    return UsernamePasswordAuthenticationToken.authenticated(
        user, null, List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
  }
}
