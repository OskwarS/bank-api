package pl.oskar.bankapi.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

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
import pl.oskar.bankapi.account.AccountKind;
import pl.oskar.bankapi.account.AccountRepository;
import pl.oskar.bankapi.account.Currency;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TransferIntegrationTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	LedgerEntryRepository entries;

	@Autowired
	AccountRepository accounts;

	@Test
	void transferMovesMoneyAndKeepsLedgerBalanced() throws Exception {
		TestAuth.Session alice = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		TestAuth.Session bob = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(alice, "PLN");
		String to = createAccount(bob, "PLN");
		deposit(alice, from, 1000);

		String json = transfer(alice, from, to, "300").andExpect(status().isCreated())
			.andExpect(jsonPath("$.transactionId").isNotEmpty())
			.andExpect(jsonPath("$.fromAccountId").value(from))
			.andExpect(jsonPath("$.toAccountId").value(to))
			.andExpect(jsonPath("$.amountMinor").value(300))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertBalance(alice, from, 700);
		assertBalance(bob, to, 300);

		UUID transactionId = UUID.fromString(JsonPath.read(json, "$.transactionId"));
		List<LedgerEntry> posted = entries.findAllByTransactionId(transactionId);
		assertThat(posted).hasSize(2);
		assertThat(posted.stream().mapToLong(LedgerEntry::getAmountMinor).sum()).isZero();
		assertThat(posted).anySatisfy(e -> {
			assertThat(e.getAccountId()).isEqualTo(UUID.fromString(from));
			assertThat(e.getAmountMinor()).isEqualTo(-300);
		});
		assertThat(posted).anySatisfy(e -> {
			assertThat(e.getAccountId()).isEqualTo(UUID.fromString(to));
			assertThat(e.getAmountMinor()).isEqualTo(300);
		});
	}

	@Test
	void wholeBalanceCanBeTransferred() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "EUR");
		String to = createAccount(session, "EUR");
		deposit(session, from, 500);

		transfer(session, from, to, "500").andExpect(status().isCreated());

		assertBalance(session, from, 0);
		assertBalance(session, to, 500);
	}

	@Test
	void insufficientFundsReturns422AndChangesNothing() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "PLN");
		String to = createAccount(session, "PLN");
		deposit(session, from, 100);

		transfer(session, from, to, "101").andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.status").value(422));

		assertBalance(session, from, 100);
		assertBalance(session, to, 0);
	}

	@Test
	void sameAccountReturns400() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String account = createAccount(session, "PLN");
		deposit(session, account, 100);

		transfer(session, account, account, "50").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400));

		assertBalance(session, account, 100);
	}

	@Test
	void currencyMismatchReturns422() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "PLN");
		String to = createAccount(session, "EUR");
		deposit(session, from, 1000);

		transfer(session, from, to, "100").andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.status").value(422));

		assertBalance(session, from, 1000);
		assertBalance(session, to, 0);
	}

	@Test
	void negativeOrZeroAmountReturns400() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "PLN");
		String to = createAccount(session, "PLN");
		deposit(session, from, 1000);

		for (String amount : new String[] { "0", "-100" }) {
			transfer(session, from, to, amount).andExpect(status().isBadRequest());
		}
		assertBalance(session, from, 1000);
		assertBalance(session, to, 0);
	}

	@Test
	void malformedRequestReturns400() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "PLN");
		String to = createAccount(session, "PLN");
		deposit(session, from, 1000);

		// Fraction, beyond long range, above the per-operation limit, missing.
		for (String amount : new String[] { "10.5", "9223372036854775808", "100000000001", "null" }) {
			transfer(session, from, to, amount).andExpect(status().isBadRequest());
		}
		post(session, "{\"toAccountId\":\"" + to + "\",\"amountMinor\":10}").andExpect(status().isBadRequest());
		post(session, "{\"fromAccountId\":\"" + from + "\",\"amountMinor\":10}").andExpect(status().isBadRequest());
		post(session, "{\"fromAccountId\":\"nope\",\"toAccountId\":\"" + to + "\",\"amountMinor\":10}")
			.andExpect(status().isBadRequest());

		assertBalance(session, from, 1000);
		assertBalance(session, to, 0);
	}

	@Test
	void unknownTargetReturns404() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "PLN");
		deposit(session, from, 1000);
		String external = accounts.findByKindAndCurrency(AccountKind.EXTERNAL, Currency.PLN)
			.orElseThrow()
			.getId()
			.toString();

		transfer(session, from, UUID.randomUUID().toString(), "100").andExpect(status().isNotFound());
		transfer(session, from, external, "100").andExpect(status().isNotFound());

		assertBalance(session, from, 1000);
	}

	@Test
	void transferFromForeignAccountReturns404() throws Exception {
		TestAuth.Session owner = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		TestAuth.Session thief = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String victim = createAccount(owner, "PLN");
		String loot = createAccount(thief, "PLN");
		deposit(owner, victim, 1000);

		transfer(thief, victim, loot, "100").andExpect(status().isNotFound());

		assertBalance(owner, victim, 1000);
		assertBalance(thief, loot, 0);
	}

	@Test
	void transfersRequireToken() throws Exception {
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/transfers")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{}")).andExpect(status().isUnauthorized());
	}

	private ResultActions transfer(TestAuth.Session session, String from, String to, String amount)
			throws Exception {
		return post(session,
				"{\"fromAccountId\":\"" + from + "\",\"toAccountId\":\"" + to + "\",\"amountMinor\":" + amount + "}");
	}

	private ResultActions post(TestAuth.Session session, String body) throws Exception {
		return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/transfers")
			.header("Authorization", session.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private void deposit(TestAuth.Session session, String accountId, long amount) throws Exception {
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
			.post("/api/accounts/{id}/deposits", accountId)
			.header("Authorization", session.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"amountMinor\":" + amount + "}")).andExpect(status().isCreated());
	}

	private void assertBalance(TestAuth.Session session, String accountId, long expected) throws Exception {
		mvc.perform(get("/api/accounts/{id}", accountId).header("Authorization", session.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.balanceMinor").value(expected));
	}

	private String createAccount(TestAuth.Session session, String currency) throws Exception {
		String json = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
			.post("/api/accounts")
			.header("Authorization", session.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"currency\":\"" + currency + "\"}"))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(json, "$.id");
	}

}
