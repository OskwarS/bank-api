package pl.oskar.bankapi.ledger;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import pl.oskar.bankapi.TestAuth;
import pl.oskar.bankapi.TestcontainersConfiguration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HistoryIntegrationTest {

	@Autowired
	MockMvc mvc;

	@Test
	void historyListsDepositAndTransferNewestFirst() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "PLN");
		String to = createAccount(session, "PLN");
		String depositTx = transactionId(deposit(session, from, 1000));
		String transferTx = transactionId(transfer(session, from, to, 300));

		history(session, from, "").andExpect(status().isOk())
			.andExpect(jsonPath("$.content", hasSize(2)))
			.andExpect(jsonPath("$.content[0].transactionId").value(transferTx))
			.andExpect(jsonPath("$.content[0].amountMinor").value(-300))
			.andExpect(jsonPath("$.content[0].createdAt").isNotEmpty())
			.andExpect(jsonPath("$.content[1].transactionId").value(depositTx))
			.andExpect(jsonPath("$.content[1].amountMinor").value(1000))
			.andExpect(jsonPath("$.page").value(0))
			.andExpect(jsonPath("$.size").value(20))
			.andExpect(jsonPath("$.totalElements").value(2));

		// The receiving side sees only its own entry, with a positive amount.
		history(session, to, "").andExpect(status().isOk())
			.andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].transactionId").value(transferTx))
			.andExpect(jsonPath("$.content[0].amountMinor").value(300));
	}

	@Test
	void pagingReturnsRequestedSlice() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String account = createAccount(session, "EUR");
		for (int amount = 1; amount <= 5; amount++) {
			deposit(session, account, amount);
		}

		// Newest first: 5, 4 | 3, 2 | 1
		history(session, account, "?page=0&size=2").andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].amountMinor").value(org.hamcrest.Matchers.contains(5, 4)))
			.andExpect(jsonPath("$.page").value(0))
			.andExpect(jsonPath("$.size").value(2))
			.andExpect(jsonPath("$.totalElements").value(5));
		history(session, account, "?page=1&size=2").andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].amountMinor").value(org.hamcrest.Matchers.contains(3, 2)))
			.andExpect(jsonPath("$.page").value(1));
		history(session, account, "?page=2&size=2").andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].amountMinor").value(org.hamcrest.Matchers.contains(1)));
		history(session, account, "?page=3&size=2").andExpect(status().isOk())
			.andExpect(jsonPath("$.content", hasSize(0)))
			.andExpect(jsonPath("$.totalElements").value(5));
	}

	@Test
	void sizeAbove100Returns400() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String account = createAccount(session, "PLN");

		history(session, account, "?size=100").andExpect(status().isOk());
		for (String query : new String[] { "?size=101", "?size=0", "?size=-1", "?page=-1", "?page=abc" }) {
			history(session, account, query).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400));
		}
	}

	@Test
	void foreignAccountReturns404() throws Exception {
		TestAuth.Session owner = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		TestAuth.Session stranger = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String account = createAccount(owner, "PLN");
		deposit(owner, account, 1000);

		history(stranger, account, "").andExpect(status().isNotFound());
		history(owner, account, "").andExpect(status().isOk());
	}

	@Test
	void historyRequiresToken() throws Exception {
		TestAuth.Session owner = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String account = createAccount(owner, "PLN");

		mvc.perform(get("/api/accounts/{id}/entries", account)).andExpect(status().isUnauthorized());
	}

	private ResultActions history(TestAuth.Session session, String accountId, String query) throws Exception {
		return mvc.perform(get("/api/accounts/" + accountId + "/entries" + query).header("Authorization",
				session.bearer()));
	}

	private static String transactionId(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.transactionId");
	}

	private ResultActions deposit(TestAuth.Session session, String accountId, long amount) throws Exception {
		return mvc
			.perform(post("/api/accounts/{id}/deposits", accountId).header("Authorization", session.bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"amountMinor\":" + amount + "}"))
			.andExpect(status().isCreated());
	}

	private ResultActions transfer(TestAuth.Session session, String from, String to, long amount) throws Exception {
		return mvc
			.perform(post("/api/transfers").header("Authorization", session.bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"fromAccountId\":\"" + from + "\",\"toAccountId\":\"" + to + "\",\"amountMinor\":"
						+ amount + "}"))
			.andExpect(status().isCreated());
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
