package pl.oskar.bankapi;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Test helper: registers a user and logs in, returning the user id and a bearer header value. */
public final class TestAuth {

	public static final String PASSWORD = "secret-password";

	private TestAuth() {
	}

	public record Session(UUID userId, String bearer) {
	}

	public static Session registerAndLogin(MockMvc mvc, String email) throws Exception {
		String body = credentials(email, PASSWORD);
		String registered = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String loggedIn = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		UUID userId = UUID.fromString(JsonPath.read(registered, "$.id"));
		String token = JsonPath.read(loggedIn, "$.accessToken");
		return new Session(userId, "Bearer " + token);
	}

	public static String credentials(String email, String password) {
		return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
	}

	public static String uniqueEmail() {
		return "user-" + UUID.randomUUID() + "@example.com";
	}

}
