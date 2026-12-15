package pl.oskar.bankapi.account;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, UUID> {

	Optional<Account> findByIdAndUserId(UUID id, UUID userId);

	List<Account> findAllByUserIdOrderByCreatedAtAscIdAsc(UUID userId);

	Optional<Account> findByKindAndCurrency(AccountKind kind, Currency currency);

}
