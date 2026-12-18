package pl.oskar.bankapi.common;

import org.springframework.http.HttpStatus;

/** Thrown for missing resources and for resources owned by someone else, so both look the same. */
public class NotFoundException extends DomainException {

	public NotFoundException(String message) {
		super(message);
	}

	@Override
	public HttpStatus status() {
		return HttpStatus.NOT_FOUND;
	}

}
