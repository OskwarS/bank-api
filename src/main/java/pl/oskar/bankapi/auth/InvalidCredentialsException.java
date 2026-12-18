package pl.oskar.bankapi.auth;

import org.springframework.http.HttpStatus;

import pl.oskar.bankapi.common.DomainException;

/** Wrong email or password. The message never says which of the two was wrong. */
public class InvalidCredentialsException extends DomainException {

	public InvalidCredentialsException() {
		super("Invalid email or password");
	}

	@Override
	public HttpStatus status() {
		return HttpStatus.UNAUTHORIZED;
	}

}
