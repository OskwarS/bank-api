package pl.oskar.bankapi.ledger.idempotency;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A remembered request: which transaction a user's Idempotency-Key produced, and for what body. */
@Entity
@Table(name = "idempotency_keys")
public class IdempotencyRecord {

	@EmbeddedId
	private Key id;

	@Column(name = "request_hash", nullable = false, length = 64)
	private String requestHash;

	@Column(name = "transaction_id")
	private UUID transactionId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected IdempotencyRecord() {
	}

	public Key getId() {
		return id;
	}

	public String getRequestHash() {
		return requestHash;
	}

	public UUID getTransactionId() {
		return transactionId;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	/** Keys are scoped per user: two users may pick the same key independently. */
	@Embeddable
	public record Key(@Column(name = "user_id", nullable = false) UUID userId,
			@Column(name = "idempotency_key", nullable = false, length = 100) String idempotencyKey)
			implements Serializable {
	}

}
