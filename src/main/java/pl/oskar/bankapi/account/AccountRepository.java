package pl.oskar.bankapi.account;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, UUID> {

	Optional<Account> findByIdAndUserId(UUID id, UUID userId);

	List<Account> findAllByUserIdOrderByCreatedAtAscIdAsc(UUID userId);

	Optional<Account> findByKindAndCurrency(AccountKind kind, Currency currency);

	/**
	 * Locks the rows ({@code SELECT ... FOR UPDATE}) in ascending id order, so two transactions
	 * locking the same pair always take the locks in the same order and cannot deadlock.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from Account a where a.id in :ids order by a.id")
	List<Account> findAllByIdInForUpdate(@Param("ids") Collection<UUID> ids);

}
