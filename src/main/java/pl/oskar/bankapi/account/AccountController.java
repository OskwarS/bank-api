package pl.oskar.bankapi.account;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pl.oskar.bankapi.account.dto.AccountResponse;
import pl.oskar.bankapi.account.dto.CreateAccountRequest;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

	private final AccountService accountService;

	public AccountController(AccountService accountService) {
		this.accountService = accountService;
	}

	@PostMapping
	public ResponseEntity<AccountResponse> create(Authentication auth, @Valid @RequestBody CreateAccountRequest request) {
		AccountResponse account = accountService.create(currentUserId(auth), request.currency());
		return ResponseEntity.created(URI.create("/api/accounts/" + account.id())).body(account);
	}

	@GetMapping("/{id}")
	public AccountResponse get(Authentication auth, @PathVariable UUID id) {
		return accountService.get(currentUserId(auth), id);
	}

	@GetMapping
	public List<AccountResponse> list(Authentication auth) {
		return accountService.list(currentUserId(auth));
	}

	/** The JWT subject is the user id (see JwtService). */
	private static UUID currentUserId(Authentication auth) {
		return UUID.fromString(auth.getName());
	}

}
