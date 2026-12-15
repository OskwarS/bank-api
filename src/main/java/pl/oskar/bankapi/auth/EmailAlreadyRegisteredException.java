package pl.oskar.bankapi.auth;

import org.springframework.http.HttpStatus;

import pl.oskar.bankapi.common.DomainException;

public class EmailAlreadyRegisteredException extends DomainException {

	public EmailAlreadyRegisteredException() {
		super("Email is already registered");
	}

	@Override
	public HttpStatus status() {
		return HttpStatus.CONFLICT;
	}

}
