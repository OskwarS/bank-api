package pl.oskar.bankapi.auth;

import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import pl.oskar.bankapi.auth.dto.LoginRequest;
import pl.oskar.bankapi.auth.dto.RegisterRequest;
import pl.oskar.bankapi.auth.dto.TokenResponse;
import pl.oskar.bankapi.auth.dto.UserResponse;

@Service
public class AuthService {

	private final UserRepository users;

	private final PasswordEncoder passwordEncoder;

	private final JwtService jwtService;

	/** Compared against when the email is unknown, so both failure paths cost one BCrypt check. */
	private final String dummyHash;

	public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
		this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
	}

	public UserResponse register(RegisterRequest request) {
		String email = normalize(request.email());
		if (users.existsByEmail(email)) {
			throw new EmailAlreadyRegisteredException();
		}
		try {
			User user = users.saveAndFlush(new User(email, passwordEncoder.encode(request.password())));
			return new UserResponse(user.getId(), user.getEmail());
		}
		catch (DataIntegrityViolationException ex) {
			// Another request registered the same email between the check and the insert.
			throw new EmailAlreadyRegisteredException();
		}
	}

	public TokenResponse login(LoginRequest request) {
		User user = users.findByEmail(normalize(request.email())).orElse(null);
		String hash = (user != null) ? user.getPasswordHash() : dummyHash;
		boolean matches = passwordEncoder.matches(request.password(), hash);
		if (user == null || !matches) {
			throw new InvalidCredentialsException();
		}
		return new TokenResponse(jwtService.issue(user.getId()));
	}

	private static String normalize(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

}
