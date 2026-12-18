package pl.oskar.bankapi.ledger.dto;

import java.util.List;

/** One page of an account's history, newest first. */
public record EntryPageResponse(List<EntryResponse> content, int page, int size, long totalElements) {
}
