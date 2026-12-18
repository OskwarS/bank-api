package pl.oskar.bankapi.account;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** An account. Its balance is not stored here: it is the sum of its ledger entries. */
@Entity
@Table(name = "accounts")
public class Account {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "user_id")
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, length = 3)
	private Currency currency;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private AccountKind kind;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Account() {
	}

	private Account(UUID userId, Currency currency, AccountKind kind) {
		this.userId = userId;
		this.currency = currency;
		this.kind = kind;
		this.createdAt = Instant.now();
	}

	public static Account customer(UUID userId, Currency currency) {
		return new Account(userId, currency, AccountKind.CUSTOMER);
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public Currency getCurrency() {
		return currency;
	}

	public AccountKind getKind() {
		return kind;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
