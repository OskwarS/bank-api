package pl.oskar.bankapi.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import pl.oskar.bankapi.TestAuth;
import pl.oskar.bankapi.TestcontainersConfiguration;
import pl.oskar.bankapi.account.AccountService;
import pl.oskar.bankapi.account.Currency;
import pl.oskar.bankapi.common.InsufficientFundsException;

/**
 * Fires transfers from many threads at once, straight at the services (no HTTP), to prove the row
 * locks in {@link TransferService}: no deadlock, no overdraft, no money created or lost.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TransferConcurrencyTest {

	private static final int THREADS = 16;

	@Autowired
	MockMvc mvc;

	@Autowired
	TransferService transfers;

	@Autowired
	DepositService deposits;

	@Autowired
	AccountService accounts;

	@Autowired
	LedgerEntryRepository entries;

	@Autowired
	JdbcTemplate jdbc;

	ExecutorService pool;

	@BeforeEach
	void startPool() {
		pool = Executors.newFixedThreadPool(THREADS);
	}

	@AfterEach
	void stopPool() {
		pool.shutdownNow();
	}

	@Test
	void oppositeTransfersDoNotDeadlock() throws Exception {
		UUID alice = newUser();
		UUID bob = newUser();
		UUID a = newAccount(alice, 1000);
		UUID b = newAccount(bob, 1000);

		List<Callable<UUID>> tasks = new ArrayList<>();
		for (int i = 0; i < 200; i++) {
			tasks.add(() -> transfers.transfer(alice, a, b, 1));
			tasks.add(() -> transfers.transfer(bob, b, a, 1));
		}
		List<Outcome> outcomes = runTogether(tasks, 30);

		assertThat(outcomes).allSatisfy(o -> assertThat(o.error()).isNull());
		assertThat(entries.balanceOf(a)).isEqualTo(1000);
		assertThat(entries.balanceOf(b)).isEqualTo(1000);
	}

	@Test
	void parallelTransfersNeverOverdraw() throws Exception {
		UUID owner = newUser();
		UUID from = newAccount(owner, 100);
		UUID to = newAccount(owner, 0);

		List<Callable<UUID>> tasks = new ArrayList<>();
		for (int i = 0; i < 50; i++) {
			tasks.add(() -> transfers.transfer(owner, from, to, 10));
		}
		List<Outcome> outcomes = runTogether(tasks, 30);

		assertThat(outcomes.stream().filter(o -> o.error() == null)).hasSize(10);
		assertThat(outcomes.stream().filter(o -> o.error() != null))
			.hasSize(40)
			.allSatisfy(o -> assertThat(o.error()).isInstanceOf(InsufficientFundsException.class));
		assertThat(entries.balanceOf(from)).isZero();
		assertThat(entries.balanceOf(to)).isEqualTo(100);
	}

	/**
	 * Only 3 of the 50 transfers fit. Without row locks a whole wave of transfers (as many as the
	 * connection pool allows) reads the same balance of 100 and succeeds, overdrawing the account.
	 * The test above cannot show this: there one wave of 10 x 10 spends exactly the 100.
	 */
	@Test
	void parallelTransfersNeverOverdrawWhenOnlyAFewFit() throws Exception {
		UUID owner = newUser();
		UUID from = newAccount(owner, 100);
		UUID to = newAccount(owner, 0);

		List<Callable<UUID>> tasks = new ArrayList<>();
		for (int i = 0; i < 50; i++) {
			tasks.add(() -> transfers.transfer(owner, from, to, 30));
		}
		List<Outcome> outcomes = runTogether(tasks, 30);

		assertThat(outcomes.stream().filter(o -> o.error() == null)).hasSize(3);
		assertThat(outcomes.stream().filter(o -> o.error() != null))
			.hasSize(47)
			.allSatisfy(o -> assertThat(o.error()).isInstanceOf(InsufficientFundsException.class));
		assertThat(entries.balanceOf(from)).isEqualTo(10);
		assertThat(entries.balanceOf(to)).isEqualTo(90);
	}

	@Test
	void totalMoneyIsConserved() throws Exception {
		// Four users, four accounts, every direction at once.
		List<UUID> users = new ArrayList<>();
		List<UUID> accountIds = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			UUID user = newUser();
			users.add(user);
			accountIds.add(newAccount(user, 500));
		}

		List<Callable<UUID>> tasks = new ArrayList<>();
		for (int round = 0; round < 50; round++) {
			for (int from = 0; from < 4; from++) {
				int to = (from + 1 + round % 3) % 4;
				UUID user = users.get(from);
				UUID fromId = accountIds.get(from);
				UUID toId = accountIds.get(to);
				long amount = 1 + (round + from) % 7;
				tasks.add(() -> transfers.transfer(user, fromId, toId, amount));
			}
		}
		List<Outcome> outcomes = runTogether(tasks, 30);

		// Some transfers may fairly run out of money; nothing else may go wrong.
		assertThat(outcomes).allSatisfy(o -> {
			if (o.error() != null) {
				assertThat(o.error()).isInstanceOf(InsufficientFundsException.class);
			}
		});
		long total = accountIds.stream().mapToLong(entries::balanceOf).sum();
		assertThat(total).isEqualTo(4 * 500);
		assertThat(accountIds).allSatisfy(id -> assertThat(entries.balanceOf(id)).isNotNegative());
		Long ledgerSum = jdbc.queryForObject("select coalesce(sum(amount_minor), 0) from ledger_entries", Long.class);
		assertThat(ledgerSum).isZero();
	}

	private record Outcome(UUID transactionId, Throwable error) {
	}

	/**
	 * Submits all tasks, releases them at the same moment and waits at most {@code seconds} for
	 * all of them. A task still running after that (for example stuck in a deadlock) fails the test.
	 */
	private List<Outcome> runTogether(List<Callable<UUID>> tasks, long seconds) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		List<Future<UUID>> futures = new ArrayList<>();
		for (Callable<UUID> task : tasks) {
			futures.add(pool.submit(() -> {
				start.await();
				return task.call();
			}));
		}
		start.countDown();
		pool.shutdown();
		assertThat(pool.awaitTermination(seconds, TimeUnit.SECONDS)).as("all transfers finished in time").isTrue();

		List<Outcome> outcomes = new ArrayList<>();
		for (Future<UUID> future : futures) {
			try {
				outcomes.add(new Outcome(future.get(), null));
			}
			catch (java.util.concurrent.ExecutionException ex) {
				outcomes.add(new Outcome(null, ex.getCause()));
			}
		}
		return outcomes;
	}

	private UUID newUser() throws Exception {
		return TestAuth.registerAndLogin(mvc, TestAuth.uniqueEmail()).userId();
	}

	private UUID newAccount(UUID userId, long startingBalance) {
		UUID id = accounts.create(userId, Currency.PLN).id();
		if (startingBalance > 0) {
			deposits.deposit(userId, id, startingBalance);
		}
		return id;
	}

}
