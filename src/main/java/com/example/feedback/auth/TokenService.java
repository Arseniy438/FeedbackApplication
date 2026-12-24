package com.example.feedback.auth;

import com.example.feedback.config.JwtConfig.TokenSettings;
import com.example.feedback.user.CurrentUser;
import java.time.Clock;
import java.time.Duration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class TokenService {
  public static final Duration TOKEN_TTL = Duration.ofMinutes(30);
  private final JwtEncoder encoder;
  private final TokenSettings settings;
  private final Clock clock;

  public TokenService(JwtEncoder encoder, TokenSettings settings, Clock clock) {
    this.encoder = encoder;
    this.settings = settings;
    this.clock = clock;
  }

  public TokenResponse issue(CurrentUser user) {
    var now = clock.instant();
    var claims =
        JwtClaimsSet.builder()
            .issuer(settings.issuer())
            .audience(java.util.List.of(settings.audience()))
            .subject(user.id().toString())
            .issuedAt(now)
            .expiresAt(now.plus(TOKEN_TTL))
            .build();
    String token =
        encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    return new TokenResponse(token, "Bearer", TOKEN_TTL.toSeconds());
  }
}
