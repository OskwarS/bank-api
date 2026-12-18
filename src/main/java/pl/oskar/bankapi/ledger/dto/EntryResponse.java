package pl.oskar.bankapi.ledger.dto;

import java.time.Instant;
import java.util.UUID;

/** One line of an account's history: positive is money in, negative is money out. */
public record EntryResponse(UUID transactionId, long amountMinor, Instant createdAt) {
}
