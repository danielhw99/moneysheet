package com.danielhw99.user.email;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
public interface EmailChangeRepository extends JpaRepository<EmailChangeVerification,Long> {
 @Lock(LockModeType.PESSIMISTIC_WRITE)
 @Query("select e from EmailChangeVerification e where e.userId=:userId")
 Optional<EmailChangeVerification> findLockedByUserId(Long userId);
 @Modifying @Query("delete from EmailChangeVerification e where e.sentAt < :cutoff")
 int deleteExpired(Instant cutoff);
}
