package pl.oskar.bankapi.ledger;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.oskar.bankapi.account.Account;
import pl.oskar.bankapi.account.AccountKind;
import pl.oskar.bankapi.account.AccountRepository;
import pl.oskar.bankapi.common.BusinessRuleException;
import pl.oskar.bankapi.common.InsufficientFundsException;
import pl.oskar.bankapi.common.NotFoundException;

/**
 * Moves money between two customer accounts. Both account rows are locked (in ascending id order,
 * so two opposite transfers cannot deadlock) before the balance is checked, so concurrent
 * transfers from the same account cannot overdraw it.
 */
@Service
public class TransferService {

	private final AccountRepository accounts;

	private final LedgerTransactionRepository transactions;

	private final LedgerEntryRepository entries;

	public TransferService(AccountRepository accounts, LedgerTransactionRepository transactions,
			LedgerEntryRepository entries) {
		this.accounts = accounts;
		this.transactions = transactions;
		this.entries = entries;
	}

	@Transactional
	public UUID transfer(UUID userId, UUID fromId, UUID toId, long amountMinor) {
		if (amountMinor <= 0) {
			throw new IllegalArgumentException("amountMinor must be positive");
		}
		if (fromId.equals(toId)) {
			throw new IllegalArgumentException("Source and target must differ");
		}

		List<Account> locked = accounts.findAllByIdInForUpdate(List.of(fromId, toId));
		Account from = find(locked, fromId);
		Account to = find(locked, toId);
		// A foreign source looks like a missing one, so ids cannot be probed.
		if (from == null || !userId.equals(from.getUserId())) {
			throw new NotFoundException("Account not found");
		}
		if (to == null || to.getKind() != AccountKind.CUSTOMER) {
			throw new NotFoundException("Target account not found");
		}
		if (from.getCurrency() != to.getCurrency()) {
			throw new BusinessRuleException("Accounts have different currencies");
		}
		if (entries.balanceOf(fromId) < amountMinor) {
			throw new InsufficientFundsException();
		}

		LedgerTransaction transaction = transactions.save(new LedgerTransaction(TransactionType.TRANSFER));
		entries.saveAll(List.of(
				new LedgerEntry(transaction.getId(), fromId, -amountMinor, transaction.getCreatedAt()),
				new LedgerEntry(transaction.getId(), toId, amountMinor, transaction.getCreatedAt())));
		return transaction.getId();
	}

	private static Account find(List<Account> accounts, UUID id) {
		return accounts.stream().filter(a -> a.getId().equals(id)).findFirst().orElse(null);
	}

}
