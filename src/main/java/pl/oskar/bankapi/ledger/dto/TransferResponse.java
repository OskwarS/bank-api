package pl.oskar.bankapi.ledger.dto;

import java.util.UUID;

public record TransferResponse(UUID transactionId, UUID fromAccountId, UUID toAccountId, long amountMinor) {
}
