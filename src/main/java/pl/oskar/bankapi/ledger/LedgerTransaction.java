package pl.oskar.bankapi.ledger;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One business operation (a deposit or a transfer). Its entries always sum to zero. */
@Entity
@Table(name = "ledger_transactions")
public class LedgerTransaction {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private TransactionType type;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected LedgerTransaction() {
	}

	public LedgerTransaction(TransactionType type) {
		this.type = type;
		this.createdAt = Instant.now();
	}

	public UUID getId() {
		return id;
	}

	public TransactionType getType() {
		return type;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
