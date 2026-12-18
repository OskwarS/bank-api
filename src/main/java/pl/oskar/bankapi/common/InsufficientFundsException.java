package pl.oskar.bankapi.common;

/** The source account's balance is lower than the amount to move. */
public class InsufficientFundsException extends BusinessRuleException {

	public InsufficientFundsException() {
		super("Insufficient funds");
	}

}
