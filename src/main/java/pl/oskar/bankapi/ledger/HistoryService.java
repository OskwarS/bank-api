package pl.oskar.bankapi.ledger;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.oskar.bankapi.account.AccountService;
import pl.oskar.bankapi.ledger.dto.EntryPageResponse;
import pl.oskar.bankapi.ledger.dto.EntryResponse;

/** Reads an account's ledger entries, page by page, for its owner only. */
@Service
public class HistoryService {

	private final AccountService accountService;

	private final LedgerEntryRepository entries;

	public HistoryService(AccountService accountService, LedgerEntryRepository entries) {
		this.accountService = accountService;
		this.entries = entries;
	}

	@Transactional(readOnly = true)
	public EntryPageResponse history(UUID userId, UUID accountId, int page, int size) {
		accountService.getOwned(userId, accountId);
		Page<LedgerEntry> result = entries
			.findByAccountIdOrderByCreatedAtDescIdDesc(accountId, PageRequest.of(page, size));
		return new EntryPageResponse(
				result.getContent()
					.stream()
					.map(e -> new EntryResponse(e.getTransactionId(), e.getAmountMinor(), e.getCreatedAt()))
					.toList(),
				page, size, result.getTotalElements());
	}

}
