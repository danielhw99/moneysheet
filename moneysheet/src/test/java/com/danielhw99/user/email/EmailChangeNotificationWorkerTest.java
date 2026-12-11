package com.danielhw99.user.email;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
class EmailChangeNotificationWorkerTest {
 final EmailChangeNotificationRepository notifications=mock(EmailChangeNotificationRepository.class);
 final EmailChangeRepository proofs=mock(EmailChangeRepository.class);
 final EmailChangeMailSender mail=mock(EmailChangeMailSender.class);
 final Instant now=Instant.parse("2026-12-11T00:00:00Z");
 final EmailChangeNotificationWorker worker=new EmailChangeNotificationWorker(notifications,proofs,mail,Clock.fixed(now,ZoneOffset.UTC));
 @Test void successfulDeliveryDeletesOnlyDeliveredRows(){var row=new EmailChangeNotification(7L,"old@example.com",now);when(notifications.findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(now)).thenReturn(List.of(row));worker.deliver();verify(mail).changed("old@example.com");verify(notifications).delete(row);verify(notifications).deleteExpired(now.minus(Duration.ofDays(7)));verify(proofs).deleteExpired(now.minus(Duration.ofDays(1)));}
 @Test void smtpFailureKeepsRowWithBackoffAndDoesNotAbortOtherDelivery(){var failed=new EmailChangeNotification(7L,"old@example.com",now);var success=new EmailChangeNotification(7L,"new@example.com",now);when(notifications.findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(now)).thenReturn(List.of(failed,success));doThrow(new IllegalStateException("secret")).when(mail).changed("old@example.com");worker.deliver();assertThat(failed.attempts).isEqualTo(1);assertThat(failed.nextAttemptAt).isEqualTo(now.plusSeconds(60));verify(notifications,never()).delete(failed);verify(notifications).delete(success);}
 @Test void repeatedFailuresAreCappedAtHourlyRetry(){var row=new EmailChangeNotification(7L,"old@example.com",now);row.attempts=25;when(notifications.findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(now)).thenReturn(List.of(row));doThrow(new IllegalStateException()).when(mail).changed(any());worker.deliver();assertThat(row.nextAttemptAt).isEqualTo(now.plusSeconds(3600));assertThat(row.attempts).isEqualTo(26);}
}
