package com.danielhw99.auth.google;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
public interface GoogleAccountRepository extends JpaRepository<GoogleAccount,Long> {
 Optional<GoogleAccount> findBySubject(String subject);
 Optional<GoogleAccount> findByUserId(Long userId);
 boolean existsByUserId(Long userId);
}
