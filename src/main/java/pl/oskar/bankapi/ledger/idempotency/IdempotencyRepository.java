package pl.oskar.bankapi.ledger.idempotency;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IdempotencyRepository extends JpaRepository<IdempotencyRecord, IdempotencyRecord.Key> {

	/**
	 * Claims the key. Returns 1 if this call inserted the row, 0 if it already existed. If another
	 * transaction has inserted the same key but not committed yet, PostgreSQL makes this statement
	 * wait for it, so parallel requests with one key run one after another.
	 */
	@Modifying(flushAutomatically = true)
	@Query(value = """
			insert into idempotency_keys (user_id, idempotency_key, request_hash)
			values (:userId, :key, :requestHash)
			on conflict do nothing""", nativeQuery = true)
	int claim(@Param("userId") UUID userId, @Param("key") String key, @Param("requestHash") String requestHash);

	@Modifying(flushAutomatically = true)
	@Query(value = """
			update idempotency_keys set transaction_id = :transactionId
			where user_id = :userId and idempotency_key = :key""", nativeQuery = true)
	int complete(@Param("userId") UUID userId, @Param("key") String key,
			@Param("transactionId") UUID transactionId);

}
