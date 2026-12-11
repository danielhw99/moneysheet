package com.danielhw99.user.email;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
public interface EmailChangeNotificationRepository extends JpaRepository<EmailChangeNotification,Long> {
 @Lock(LockModeType.PESSIMISTIC_WRITE)
 List<EmailChangeNotification> findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(Instant now);
 @Modifying @Query("delete from EmailChangeNotification n where n.createdAt < :cutoff") int deleteExpired(Instant cutoff);
}
