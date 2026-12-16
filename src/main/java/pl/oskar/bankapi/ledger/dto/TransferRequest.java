package pl.oskar.bankapi.ledger.dto;

import java.util.UUID;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Moves {@code amountMinor} from one of the caller's accounts to any customer account. */
public record TransferRequest(@NotNull UUID fromAccountId, @NotNull UUID toAccountId,
		@NotNull @Positive @Max(DepositRequest.MAX_AMOUNT_MINOR) Long amountMinor) {

	@AssertTrue(message = "fromAccountId and toAccountId must differ")
	public boolean isDistinctAccounts() {
		return fromAccountId == null || !fromAccountId.equals(toAccountId);
	}

}
