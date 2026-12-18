package pl.oskar.bankapi.account.dto;

import java.time.Instant;
import java.util.UUID;

import pl.oskar.bankapi.account.Currency;

public record AccountResponse(UUID id, Currency currency, long balanceMinor, Instant createdAt) {
}
