package pl.oskar.bankapi.auth;

import java.nio.charset.StandardCharsets;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code app.jwt.*}: HS256 signing secret (at least 32 bytes) and token lifetime. */
@ConfigurationProperties("app.jwt")
public record JwtProperties(String secret, long ttlMinutes) {

	public JwtProperties {
		if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
			throw new IllegalStateException("app.jwt.secret must be at least 32 bytes for HS256");
		}
		if (ttlMinutes <= 0) {
			throw new IllegalStateException("app.jwt.ttl-minutes must be positive");
		}
	}

}
