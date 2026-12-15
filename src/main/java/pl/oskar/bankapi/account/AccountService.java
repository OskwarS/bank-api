package pl.oskar.bankapi.account;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.oskar.bankapi.account.dto.AccountResponse;
import pl.oskar.bankapi.common.NotFoundException;

@Service
public class AccountService {

	private final AccountRepository accounts;

	public AccountService(AccountRepository accounts) {
		this.accounts = accounts;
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
		// Balance comes from the ledger, which arrives in a later task; until then it is 0.
		return new AccountResponse(account.getId(), account.getCurrency(), 0L, account.getCreatedAt());
	}

}
