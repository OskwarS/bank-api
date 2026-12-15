package pl.oskar.bankapi.ledger.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Amount in minor units. Capped per deposit so that balances (sums of entries) stay far from
 * the {@code long} limit.
 */
public record DepositRequest(@NotNull @Positive @Max(DepositRequest.MAX_AMOUNT_MINOR) Long amountMinor) {

	public static final long MAX_AMOUNT_MINOR = 100_000_000_000L;

}
