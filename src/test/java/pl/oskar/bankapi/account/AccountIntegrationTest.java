package pl.oskar.bankapi.account;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import pl.oskar.bankapi.TestAuth;
import pl.oskar.bankapi.TestcontainersConfiguration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountIntegrationTest {

	@Autowired
	MockMvc mvc;

	@Test
	void createAccountReturnsZeroBalance() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());

		mvc.perform(post("/api/accounts").header("Authorization", session.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"currency\":\"PLN\"}"))
			.andExpect(status().isCreated())
			.andExpect(header().exists("Location"))
			.andExpect(jsonPath("$.id").isNotEmpty())
			.andExpect(jsonPath("$.currency").value("PLN"))
			.andExpect(jsonPath("$.balanceMinor").value(0))
			.andExpect(jsonPath("$.createdAt").isNotEmpty())
			.andExpect(jsonPath("$.userId").doesNotExist());
	}

	@Test
	void ownAccountCanBeReadById() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String id = createAccount(session, "EUR");

		mvc.perform(get("/api/accounts/{id}", id).header("Authorization", session.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(id))
			.andExpect(jsonPath("$.currency").value("EUR"))
			.andExpect(jsonPath("$.balanceMinor").value(0));
	}

	@Test
	void invalidCurrencyReturns400() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());

		for (String body : new String[] { "{\"currency\":\"GBP\"}", "{\"currency\":\"pln\"}", "{\"currency\":null}",
				"{}" }) {
			mvc.perform(post("/api/accounts").header("Authorization", session.bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400));
		}
	}

	@Test
	void otherUsersAccountReturns404() throws Exception {
		TestAuth.Session owner = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		TestAuth.Session stranger = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String id = createAccount(owner, "PLN");

		mvc.perform(get("/api/accounts/{id}", id).header("Authorization", stranger.bearer()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	void unknownAccountReturns404() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());

		mvc.perform(get("/api/accounts/{id}", UUID.randomUUID()).header("Authorization", session.bearer()))
			.andExpect(status().isNotFound());
	}

	@Test
	void malformedAccountIdReturns400() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());

		mvc.perform(get("/api/accounts/not-a-uuid").header("Authorization", session.bearer()))
			.andExpect(status().isBadRequest());
	}

	@Test
	void listReturnsOnlyOwnAccounts() throws Exception {
		TestAuth.Session alice = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		TestAuth.Session bob = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String a1 = createAccount(alice, "PLN");
		String a2 = createAccount(alice, "USD");
		createAccount(bob, "PLN");

		mvc.perform(get("/api/accounts").header("Authorization", alice.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[*].id", containsInAnyOrder(a1, a2)));
	}

	@Test
	void accountsRequireToken() throws Exception {
		mvc.perform(post("/api/accounts").contentType(MediaType.APPLICATION_JSON).content("{\"currency\":\"PLN\"}"))
			.andExpect(status().isUnauthorized());
	}

	private String createAccount(TestAuth.Session session, String currency) throws Exception {
		String json = mvc.perform(post("/api/accounts").header("Authorization", session.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"currency\":\"" + currency + "\"}"))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(json, "$.id");
	}

}
