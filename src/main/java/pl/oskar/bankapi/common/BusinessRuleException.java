package pl.oskar.bankapi.common;

import org.springframework.http.HttpStatus;

/** The request is well-formed but breaks a business rule (for example a currency mismatch). */
public class BusinessRuleException extends DomainException {

	public BusinessRuleException(String message) {
		super(message);
	}

	@Override
	public HttpStatus status() {
		return HttpStatus.UNPROCESSABLE_CONTENT;
	}

}
