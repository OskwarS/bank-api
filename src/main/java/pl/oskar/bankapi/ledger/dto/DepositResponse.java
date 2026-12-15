package pl.oskar.bankapi.ledger.dto;

import java.util.UUID;

public record DepositResponse(UUID transactionId, UUID accountId, long amountMinor) {
}
