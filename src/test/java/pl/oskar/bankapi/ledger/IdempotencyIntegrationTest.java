package pl.oskar.bankapi.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import pl.oskar.bankapi.TestAuth;
import pl.oskar.bankapi.TestcontainersConfiguration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class IdempotencyIntegrationTest {

	@Autowired
	MockMvc mvc;

	@Test
	void sameKeyAndBodyCreatesOneTransfer() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "PLN");
		String to = createAccount(session, "PLN");
		deposit(session, from, 1000);
		String key = UUID.randomUUID().toString();

		String first = transactionId(transfer(session, key, from, to, 300).andExpect(status().isCreated()));
		String second = transactionId(transfer(session, key, from, to, 300).andExpect(status().isCreated())
			.andExpect(jsonPath("$.fromAccountId").value(from))
			.andExpect(jsonPath("$.toAccountId").value(to))
			.andExpect(jsonPath("$.amountMinor").value(300)));

		assertThat(second).isEqualTo(first);
		assertBalance(session, from, 700);
		assertBalance(session, to, 300);
	}

	@Test
	void sameKeyDifferentBodyReturns422() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "PLN");
		String to = createAccount(session, "PLN");
		String other = createAccount(session, "PLN");
		deposit(session, from, 1000);
		String key = UUID.randomUUID().toString();

		transfer(session, key, from, to, 300).andExpect(status().isCreated());
		transfer(session, key, from, to, 400).andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.status").value(422));
		transfer(session, key, from, other, 300).andExpect(status().isUnprocessableContent());

		assertBalance(session, from, 700);
		assertBalance(session, to, 300);
		assertBalance(session, other, 0);
	}

	@Test
	void sameKeyDifferentUserIsIndependent() throws Exception {
		TestAuth.Session alice = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		TestAuth.Session bob = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String aliceFrom = createAccount(alice, "PLN");
		String aliceTo = createAccount(alice, "PLN");
		String bobFrom = createAccount(bob, "PLN");
		String bobTo = createAccount(bob, "PLN");
		deposit(alice, aliceFrom, 1000);
		deposit(bob, bobFrom, 1000);
		String key = UUID.randomUUID().toString();

		String aliceTx = transactionId(transfer(alice, key, aliceFrom, aliceTo, 100).andExpect(status().isCreated()));
		String bobTx = transactionId(transfer(bob, key, bobFrom, bobTo, 200).andExpect(status().isCreated()));

		assertThat(bobTx).isNotEqualTo(aliceTx);
		assertBalance(alice, aliceFrom, 900);
		assertBalance(bob, bobFrom, 800);
	}

	@Test
	void parallelRequestsWithSameKeyMoveMoneyOnce() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "PLN");
		String to = createAccount(session, "PLN");
		deposit(session, from, 1000);
		String key = UUID.randomUUID().toString();

		ExecutorService pool = Executors.newFixedThreadPool(10);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			futures.add(pool.submit(() -> {
				start.await();
				return transfer(session, key, from, to, 300).andReturn().getResponse();
			}));
		}
		start.countDown();
		pool.shutdown();
		assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

		List<String> ids = new ArrayList<>();
		for (Future<MockHttpServletResponse> future : futures) {
			MockHttpServletResponse response = future.get();
			assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
			ids.add(JsonPath.read(response.getContentAsString(), "$.transactionId"));
		}
		assertThat(ids).containsOnly(ids.get(0));
		assertBalance(session, from, 700);
		assertBalance(session, to, 300);
	}

	@Test
	void failedTransferDoesNotUseUpTheKey() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "PLN");
		String to = createAccount(session, "PLN");
		String key = UUID.randomUUID().toString();

		transfer(session, key, from, to, 300).andExpect(status().isUnprocessableContent());
		deposit(session, from, 1000);
		transfer(session, key, from, to, 300).andExpect(status().isCreated());

		assertBalance(session, from, 700);
		assertBalance(session, to, 300);
	}

	@Test
	void malformedKeyReturns400() throws Exception {
		TestAuth.Session session = TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail());
		String from = createAccount(session, "PLN");
		String to = createAccount(session, "PLN");
		deposit(session, from, 1000);

		transfer(session, "not-a-uuid", from, to, 300).andExpect(status().isBadRequest());

		assertBalance(session, from, 1000);
	}

	private ResultActions transfer(TestAuth.Session session, String key, String from, String to, long amount)
			throws Exception {
		return mvc.perform(post("/api/transfers").header("Authorization", session.bearer())
			.header("Idempotency-Key", key)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"fromAccountId\":\"" + from + "\",\"toAccountId\":\"" + to + "\",\"amountMinor\":" + amount
					+ "}"));
	}

	private static String transactionId(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.transactionId");
	}

	private void deposit(TestAuth.Session session, String accountId, long amount) throws Exception {
		mvc.perform(post("/api/accounts/{id}/deposits", accountId).header("Authorization", session.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"amountMinor\":" + amount + "}")).andExpect(status().isCreated());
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
