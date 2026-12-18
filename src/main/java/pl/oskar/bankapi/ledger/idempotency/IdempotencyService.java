package pl.oskar.bankapi.ledger.idempotency;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.oskar.bankapi.common.BusinessRuleException;

/**
 * Runs an operation at most once per (user, Idempotency-Key). A repeat with the same request gets
 * the first result back; a repeat with a different request is refused.
 */
@Service
public class IdempotencyService {

	private final IdempotencyRepository records;

	public IdempotencyService(IdempotencyRepository records) {
		this.records = records;
	}

	/**
	 * The key row and everything {@code action} writes share one database transaction: if the
	 * action fails, the key is rolled back with it and the client may retry with the same key.
	 */
	@Transactional
	public UUID execute(UUID userId, String key, String requestHash, Supplier<UUID> action) {
		if (records.claim(userId, key, requestHash) == 1) {
			UUID transactionId = action.get();
			records.complete(userId, key, transactionId);
			return transactionId;
		}
		// The key was used before and that transaction has committed (claim waited for it).
		IdempotencyRecord existing = records.findById(new IdempotencyRecord.Key(userId, key))
			.orElseThrow(() -> new IllegalStateException("Idempotency key vanished: " + key));
		if (!existing.getRequestHash().equals(requestHash)) {
			throw new BusinessRuleException("Idempotency-Key was already used with a different request");
		}
		return existing.getTransactionId();
	}

	/** SHA-256 of the request's canonical form, as 64 hex characters. */
	public static String hash(String canonicalRequest) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
				.digest(canonicalRequest.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 is always available", ex);
		}
	}

}
