package pl.oskar.bankapi.ledger;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import pl.oskar.bankapi.ledger.dto.DepositRequest;
import pl.oskar.bankapi.ledger.dto.DepositResponse;

@RestController
public class LedgerController {

	private final DepositService depositService;

	public LedgerController(DepositService depositService) {
		this.depositService = depositService;
	}

	@PostMapping("/api/accounts/{id}/deposits")
	@ResponseStatus(HttpStatus.CREATED)
	public DepositResponse deposit(Authentication auth, @PathVariable UUID id,
			@Valid @RequestBody DepositRequest request) {
		UUID transactionId = depositService.deposit(UUID.fromString(auth.getName()), id, request.amountMinor());
		return new DepositResponse(transactionId, id, request.amountMinor());
	}

}
