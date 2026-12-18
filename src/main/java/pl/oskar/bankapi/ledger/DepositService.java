package pl.oskar.bankapi.ledger;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.oskar.bankapi.account.Account;
import pl.oskar.bankapi.account.AccountKind;
import pl.oskar.bankapi.account.AccountRepository;
import pl.oskar.bankapi.account.AccountService;

/**
 * Money entering the bank: the customer's account is credited and the EXTERNAL account of the
 * same currency is debited, so the transaction still sums to zero.
 */
@Service
public class DepositService {

	private final AccountService accountService;

	private final AccountRepository accounts;

	private final LedgerTransactionRepository transactions;

	private final LedgerEntryRepository entries;

	public DepositService(AccountService accountService, AccountRepository accounts,
			LedgerTransactionRepository transactions, LedgerEntryRepository entries) {
		this.accountService = accountService;
		this.accounts = accounts;
		this.transactions = transactions;
		this.entries = entries;
	}

	@Transactional
	public UUID deposit(UUID userId, UUID accountId, long amountMinor) {
		if (amountMinor <= 0) {
			throw new IllegalArgumentException("amountMinor must be positive");
		}
		Account account = accountService.getOwned(userId, accountId);
		Account external = accounts.findByKindAndCurrency(AccountKind.EXTERNAL, account.getCurrency())
			.orElseThrow(() -> new IllegalStateException("No EXTERNAL account for " + account.getCurrency()));

		LedgerTransaction transaction = transactions.save(new LedgerTransaction(TransactionType.DEPOSIT));
		entries.saveAll(List.of(
				new LedgerEntry(transaction.getId(), account.getId(), amountMinor, transaction.getCreatedAt()),
				new LedgerEntry(transaction.getId(), external.getId(), -amountMinor, transaction.getCreatedAt())));
		return transaction.getId();
	}

}
