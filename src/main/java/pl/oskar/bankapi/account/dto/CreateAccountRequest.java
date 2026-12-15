package pl.oskar.bankapi.account.dto;

import jakarta.validation.constraints.NotNull;

import pl.oskar.bankapi.account.Currency;

/** An unknown currency code fails JSON parsing and is answered with 400. */
public record CreateAccountRequest(@NotNull Currency currency) {
}
