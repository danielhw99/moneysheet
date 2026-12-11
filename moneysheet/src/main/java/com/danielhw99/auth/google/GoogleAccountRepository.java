package com.danielhw99.auth.google;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
public interface GoogleAccountRepository extends JpaRepository<GoogleAccount,Long> {
 Optional<GoogleAccount> findBySubject(String subject);
 @Lock(LockModeType.PESSIMISTIC_WRITE)
 Optional<GoogleAccount> findByUserId(Long userId);
 boolean existsByUserId(Long userId);
}
