package pl.oskar.bankapi.ledger;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import pl.oskar.bankapi.ledger.dto.DepositRequest;
import pl.oskar.bankapi.ledger.dto.DepositResponse;
import pl.oskar.bankapi.ledger.dto.EntryPageResponse;
import pl.oskar.bankapi.ledger.dto.TransferRequest;
import pl.oskar.bankapi.ledger.dto.TransferResponse;
import pl.oskar.bankapi.ledger.idempotency.IdempotencyService;

@RestController
public class LedgerController {

	private final DepositService depositService;

	private final TransferService transferService;

	private final IdempotencyService idempotencyService;

	private final HistoryService historyService;

	public LedgerController(DepositService depositService, TransferService transferService,
			IdempotencyService idempotencyService, HistoryService historyService) {
		this.depositService = depositService;
		this.transferService = transferService;
		this.idempotencyService = idempotencyService;
		this.historyService = historyService;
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
	public TransferResponse transfer(Authentication auth,
			@RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey,
			@Valid @RequestBody TransferRequest request) {
		UUID userId = UUID.fromString(auth.getName());
		UUID transactionId;
		if (idempotencyKey == null) {
			transactionId = transferService.transfer(userId, request.fromAccountId(), request.toAccountId(),
					request.amountMinor());
		}
		else {
			String requestHash = IdempotencyService
				.hash(request.fromAccountId() + "|" + request.toAccountId() + "|" + request.amountMinor());
			transactionId = idempotencyService.execute(userId, idempotencyKey.toString(), requestHash,
					() -> transferService.transfer(userId, request.fromAccountId(), request.toAccountId(),
							request.amountMinor()));
		}
		return new TransferResponse(transactionId, request.fromAccountId(), request.toAccountId(),
				request.amountMinor());
	}

	@GetMapping("/api/accounts/{id}/entries")
	public EntryPageResponse history(Authentication auth, @PathVariable UUID id,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		return historyService.history(UUID.fromString(auth.getName()), id, page, size);
	}

}
