package pl.oskar.bankapi.common;

import org.springframework.http.HttpStatus;

/** A business error that maps to a fixed HTTP status in {@link ApiExceptionHandler}. */
public abstract class DomainException extends RuntimeException {

	protected DomainException(String message) {
		super(message);
	}

	public abstract HttpStatus status();

}
