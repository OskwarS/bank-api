package pl.oskar.bankapi.auth;

import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;

import pl.oskar.bankapi.TestAuth;
import pl.oskar.bankapi.TestcontainersConfiguration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthIntegrationTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JwtEncoder jwtEncoder;

	@Test
	void registerThenLoginReturnsToken() throws Exception {
		String email = TestAuth.uniqueEmail();
		String body = TestAuth.credentials(email, TestAuth.PASSWORD);

		mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNotEmpty())
			.andExpect(jsonPath("$.email").value(email))
			.andExpect(jsonPath("$.password").doesNotExist())
			.andExpect(jsonPath("$.passwordHash").doesNotExist());

		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").value(not(emptyString())));
	}

	@Test
	void duplicateEmailReturns409() throws Exception {
		String body = TestAuth.credentials(TestAuth.uniqueEmail(), TestAuth.PASSWORD);
		mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated());

		mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409));
	}

	@Test
	void wrongPasswordReturns401() throws Exception {
		String email = TestAuth.uniqueEmail();
		mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
			.content(TestAuth.credentials(email, TestAuth.PASSWORD))).andExpect(status().isCreated());

		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content(TestAuth.credentials(email, "wrong-password")))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.status").value(401));
	}

	@Test
	void unknownEmailLoginReturns401() throws Exception {
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content(TestAuth.credentials(TestAuth.uniqueEmail(), TestAuth.PASSWORD)))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void protectedEndpointWithoutTokenReturns401() throws Exception {
		mvc.perform(get("/api/accounts")).andExpect(status().isUnauthorized());
	}

	@Test
	void validTokenPassesSecurity() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());

		mvc.perform(get("/api/accounts").header("Authorization", session.bearer()))
			.andExpect(status().isOk());
	}

	@Test
	void tamperedTokenReturns401() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String token = session.bearer().substring("Bearer ".length());
		String[] parts = token.split("\\.");
		// Claim to be another user while keeping the original signature.
		String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
			.replace(session.userId().toString(), UUID.randomUUID().toString());
		String tampered = parts[0] + "."
				+ Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8))
				+ "." + parts[2];

		mvc.perform(get("/api/accounts").header("Authorization", "Bearer " + tampered))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void expiredTokenReturns401() throws Exception {
		Instant past = Instant.now().minus(Duration.ofHours(2));
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer(JwtService.ISSUER)
			.subject(UUID.randomUUID().toString())
			.issuedAt(past)
			.expiresAt(past.plus(Duration.ofMinutes(60)))
			.build();
		String token = jwtEncoder
			.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();

		mvc.perform(get("/api/accounts").header("Authorization", "Bearer " + token))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void shortPasswordReturns400() throws Exception {
		mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
			.content(TestAuth.credentials(TestAuth.uniqueEmail(), "short7c")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400));
	}

	@Test
	void invalidEmailReturns400() throws Exception {
		mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
			.content(TestAuth.credentials("not-an-email", TestAuth.PASSWORD)))
			.andExpect(status().isBadRequest());
	}

	/** BCrypt's limit is 72 bytes, not characters: 40 x "ż" is 40 characters but 80 bytes in UTF-8. */
	@Test
	void passwordOver72BytesReturns400() throws Exception {
		String email = TestAuth.uniqueEmail();
		mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
			.content(TestAuth.credentials(email, "ż".repeat(40))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400));
		// Exactly 72 bytes is still fine.
		mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
			.content(TestAuth.credentials(email, "ż".repeat(36))))
			.andExpect(status().isCreated());
	}

	@Test
	void overlongPasswordOnLoginReturns401() throws Exception {
		String email = TestAuth.uniqueEmail();
		TestAuth.registerAndLogin(mvc, email);

		for (String who : new String[] { email, TestAuth.uniqueEmail() }) {
			mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(TestAuth.credentials(who, "x".repeat(100))))
				.andExpect(status().isUnauthorized());
		}
	}

	@Test
	void healthIsPublic() throws Exception {
		mvc.perform(get("/actuator/health")).andExpect(status().isOk());
	}

}
