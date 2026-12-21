package com.danielhw99.auth.reset;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetRepository extends JpaRepository<PasswordResetChallenge,String> {
 @Modifying
 @Query(value="INSERT INTO password_reset_challenges(email_key,request_count,attempts,consumed) VALUES (:email,0,0,false) ON DUPLICATE KEY UPDATE email_key=email_key",nativeQuery=true)
 void ensure(@Param("email") String email);
 @Lock(LockModeType.PESSIMISTIC_WRITE)
 @Query("select r from PasswordResetChallenge r where r.emailKey=:email")
 Optional<PasswordResetChallenge> findLockedByEmailKey(@Param("email") String email);
 @Modifying
 @Query("delete from PasswordResetChallenge r where r.sentAt < :cutoff")
 int deleteExpired(@Param("cutoff") Instant cutoff);
}
