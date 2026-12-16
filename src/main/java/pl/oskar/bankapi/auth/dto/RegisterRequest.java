package pl.oskar.bankapi.auth.dto;

import java.nio.charset.StandardCharsets;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * BCrypt accepts at most 72 bytes of password. {@code @Size} counts characters, and a character
 * such as "ż" takes 2 bytes in UTF-8, so the byte length is checked separately.
 */
public record RegisterRequest(@NotBlank @Email @Size(max = 254) String email,
		@NotBlank @Size(min = 8, max = 72) String password) {

	public static final int MAX_PASSWORD_BYTES = 72;

	@AssertTrue(message = "password must be at most 72 bytes in UTF-8")
	public boolean isPasswordWithinBcryptLimit() {
		return password == null || password.getBytes(StandardCharsets.UTF_8).length <= MAX_PASSWORD_BYTES;
	}

}
