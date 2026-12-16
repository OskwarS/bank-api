package pl.oskar.bankapi.ledger;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

	/** The balance of an account: the sum of all its entries (0 when it has none). */
	@Query("select coalesce(sum(e.amountMinor), 0) from LedgerEntry e where e.accountId = :accountId")
	long balanceOf(@Param("accountId") UUID accountId);

	List<LedgerEntry> findAllByTransactionId(UUID transactionId);

	/**
	 * Newest first; the id breaks ties between entries with the same timestamp so pages never
	 * overlap. Served by the index on (account_id, created_at desc, id desc) from V4.
	 */
	Page<LedgerEntry> findByAccountIdOrderByCreatedAtDescIdDesc(UUID accountId, Pageable pageable);

}
