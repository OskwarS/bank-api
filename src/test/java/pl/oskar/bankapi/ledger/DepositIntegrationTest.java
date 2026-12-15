package pl.oskar.bankapi.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import pl.oskar.bankapi.account.Account;
import pl.oskar.bankapi.account.AccountKind;
import pl.oskar.bankapi.account.AccountRepository;
import pl.oskar.bankapi.account.Currency;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DepositIntegrationTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	LedgerEntryRepository entries;

	@Autowired
	AccountRepository accounts;

	@Test
	void depositIncreasesBalance() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String accountId = createAccount(session, "PLN");

		deposit(session, accountId, "1500").andExpect(status().isCreated())
			.andExpect(jsonPath("$.transactionId").isNotEmpty())
			.andExpect(jsonPath("$.accountId").value(accountId))
			.andExpect(jsonPath("$.amountMinor").value(1500));
		deposit(session, accountId, "500").andExpect(status().isCreated());

		assertBalance(session, accountId, 2000);
		mvc.perform(get("/api/accounts").header("Authorization", session.bearer()))
			.andExpect(jsonPath("$[0].balanceMinor").value(2000));
	}

	@Test
	void depositEntriesSumToZero() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String accountId = createAccount(session, "EUR");

		String json = deposit(session, accountId, "750").andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		UUID transactionId = UUID.fromString(JsonPath.read(json, "$.transactionId"));

		List<LedgerEntry> posted = entries.findAllByTransactionId(transactionId);
		assertThat(posted).hasSize(2);
		assertThat(posted.stream().mapToLong(LedgerEntry::getAmountMinor).sum()).isZero();

		LedgerEntry credit = posted.stream().filter(e -> e.getAmountMinor() > 0).findFirst().orElseThrow();
		LedgerEntry debit = posted.stream().filter(e -> e.getAmountMinor() < 0).findFirst().orElseThrow();
		assertThat(credit.getAccountId()).isEqualTo(UUID.fromString(accountId));
		assertThat(credit.getAmountMinor()).isEqualTo(750);
		Account external = accounts.findById(debit.getAccountId()).orElseThrow();
		assertThat(external.getKind()).isEqualTo(AccountKind.EXTERNAL);
		assertThat(external.getCurrency()).isEqualTo(Currency.EUR);
	}

	@Test
	void zeroOrNegativeDepositReturns400() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String accountId = createAccount(session, "PLN");

		for (String amount : new String[] { "0", "-100" }) {
			deposit(session, accountId, amount).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400));
		}
		assertBalance(session, accountId, 0);
	}

	@Test
	void malformedAmountReturns400() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String accountId = createAccount(session, "PLN");

		// Fraction, beyond long range, above the per-deposit limit, missing.
		for (String amount : new String[] { "10.5", "9223372036854775808", "100000000001", "null" }) {
			deposit(session, accountId, amount).andExpect(status().isBadRequest());
		}
		assertBalance(session, accountId, 0);
	}

	@Test
	void depositToForeignAccountReturns404() throws Exception {
		TestAuth.Session owner = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		TestAuth.Session stranger = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String accountId = createAccount(owner, "PLN");

		deposit(stranger, accountId, "1000").andExpect(status().isNotFound());
		assertBalance(owner, accountId, 0);
	}

	@Test
	void externalAccountIsNotReachableByUsers() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		UUID externalId = accounts.findByKindAndCurrency(AccountKind.EXTERNAL, Currency.PLN).orElseThrow().getId();

		mvc.perform(get("/api/accounts/{id}", externalId).header("Authorization", session.bearer()))
			.andExpect(status().isNotFound());
		deposit(session, externalId.toString(), "100").andExpect(status().isNotFound());
	}

	private ResultActions deposit(TestAuth.Session session, String accountId, String amount) throws Exception {
		return mvc.perform(post("/api/accounts/{id}/deposits", accountId).header("Authorization", session.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"amountMinor\":" + amount + "}"));
	}

	private void assertBalance(TestAuth.Session session, String accountId, long expected) throws Exception {
		mvc.perform(get("/api/accounts/{id}", accountId).header("Authorization", session.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.balanceMinor").value(expected));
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
