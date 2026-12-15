package pl.oskar.bankapi.account;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.oskar.bankapi.account.dto.AccountResponse;
import pl.oskar.bankapi.common.NotFoundException;
import pl.oskar.bankapi.ledger.LedgerEntryRepository;

@Service
public class AccountService {

	private final AccountRepository accounts;

	private final LedgerEntryRepository entries;

	public AccountService(AccountRepository accounts, LedgerEntryRepository entries) {
		this.accounts = accounts;
		this.entries = entries;
	}

	@Transactional
	public AccountResponse create(UUID userId, Currency currency) {
		return toResponse(accounts.save(Account.customer(userId, currency)));
	}

	@Transactional(readOnly = true)
	public AccountResponse get(UUID userId, UUID accountId) {
		return toResponse(getOwned(userId, accountId));
	}

	@Transactional(readOnly = true)
	public List<AccountResponse> list(UUID userId) {
		return accounts.findAllByUserIdOrderByCreatedAtAscIdAsc(userId).stream().map(this::toResponse).toList();
	}

	/**
	 * Returns the account if it exists and belongs to the user. A foreign account gives the
	 * same {@link NotFoundException} as a missing one, so callers cannot probe for ids.
	 */
	@Transactional(readOnly = true)
	public Account getOwned(UUID userId, UUID accountId) {
		return accounts.findByIdAndUserId(accountId, userId)
			.orElseThrow(() -> new NotFoundException("Account not found"));
	}

	private AccountResponse toResponse(Account account) {
		long balance = entries.balanceOf(account.getId());
		return new AccountResponse(account.getId(), account.getCurrency(), balance, account.getCreatedAt());
	}

}
