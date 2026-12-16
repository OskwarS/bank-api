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
import pl.oskar.bankapi.ledger.dto.TransferRequest;
import pl.oskar.bankapi.ledger.dto.TransferResponse;

@RestController
public class LedgerController {

	private final DepositService depositService;

	private final TransferService transferService;

	public LedgerController(DepositService depositService, TransferService transferService) {
		this.depositService = depositService;
		this.transferService = transferService;
	}

	@PostMapping("/api/accounts/{id}/deposits")
	@ResponseStatus(HttpStatus.CREATED)
	public DepositResponse deposit(Authentication auth, @PathVariable UUID id,
			@Valid @RequestBody DepositRequest request) {
		UUID transactionId = depositService.deposit(UUID.fromString(auth.getName()), id, request.amountMinor());
		return new DepositResponse(transactionId, id, request.amountMinor());
	}

	@PostMapping("/api/transfers")
	@ResponseStatus(HttpStatus.CREATED)
	public TransferResponse transfer(Authentication auth, @Valid @RequestBody TransferRequest request) {
		UUID transactionId = transferService.transfer(UUID.fromString(auth.getName()), request.fromAccountId(),
				request.toAccountId(), request.amountMinor());
		return new TransferResponse(transactionId, request.fromAccountId(), request.toAccountId(),
				request.amountMinor());
	}

}
