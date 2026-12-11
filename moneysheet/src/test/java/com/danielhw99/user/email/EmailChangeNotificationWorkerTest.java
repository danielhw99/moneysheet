package com.danielhw99.user.email;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
class EmailChangeNotificationWorkerTest {
 final EmailChangeNotificationRepository notifications=mock(EmailChangeNotificationRepository.class);
 final EmailChangeRepository proofs=mock(EmailChangeRepository.class);
 final EmailChangeMailSender mail=mock(EmailChangeMailSender.class);
 final PlatformTransactionManager transactions=mock(PlatformTransactionManager.class);
 final SimpleTransactionStatus cleanupStatus=new SimpleTransactionStatus();
 final Instant now=Instant.parse("2026-12-11T00:00:00Z");
 final EmailChangeNotificationWorker worker=new EmailChangeNotificationWorker(notifications,proofs,mail,Clock.fixed(now,ZoneOffset.UTC),transactions);
 @BeforeEach void cleanupTransaction(){when(transactions.getTransaction(any())).thenReturn(cleanupStatus);}
 @Test void successfulDeliveryDeletesOnlyDeliveredRows(){var row=new EmailChangeNotification(7L,"old@example.com",now);when(notifications.findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(now)).thenReturn(List.of(row));worker.deliver();verify(mail).changed("old@example.com");verify(notifications).delete(row);verify(notifications).deleteExpired(now.minus(Duration.ofDays(7)));verify(proofs).deleteExpired(now.minus(Duration.ofDays(1)));}
 @Test void smtpFailureKeepsRowWithBackoffAndDoesNotAbortOtherDelivery(){var failed=new EmailChangeNotification(7L,"old@example.com",now);var success=new EmailChangeNotification(7L,"new@example.com",now);when(notifications.findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(now)).thenReturn(List.of(failed,success));doThrow(new IllegalStateException("secret")).when(mail).changed("old@example.com");worker.deliver();assertThat(failed.attempts).isEqualTo(1);assertThat(failed.nextAttemptAt).isEqualTo(now.plusSeconds(60));verify(notifications,never()).delete(failed);verify(notifications).delete(success);var sent=inOrder(mail);sent.verify(mail).changed("old@example.com");sent.verify(mail).changed("new@example.com");}
 @Test void repeatedFailuresAreCappedAtHourlyRetry(){var row=new EmailChangeNotification(7L,"old@example.com",now);row.attempts=25;when(notifications.findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(now)).thenReturn(List.of(row));doThrow(new IllegalStateException()).when(mail).changed(any());worker.deliver();assertThat(row.nextAttemptAt).isEqualTo(now.plusSeconds(3600));assertThat(row.attempts).isEqualTo(26);}
 @Test void proofCleanupCommitsItsOwnTransactionBeforeNotificationQueryAndSmtp(){
  when(notifications.findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(now)).thenReturn(List.of(new EmailChangeNotification(7L,"new@example.com",now)));
  worker.deliver();var ordered=inOrder(transactions,proofs,notifications,mail);
  ordered.verify(transactions).getTransaction(argThat(definition->definition.getPropagationBehavior()==TransactionDefinition.PROPAGATION_REQUIRES_NEW));
  ordered.verify(proofs).deleteExpired(now.minus(Duration.ofDays(1)));ordered.verify(transactions).commit(cleanupStatus);
  ordered.verify(notifications).findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(now);ordered.verify(mail).changed("new@example.com");
 }
 @Test void cleanupFailureRollsBackSeparatelyAndStillSendsNotifications(){
  when(notifications.findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(now)).thenReturn(List.of(new EmailChangeNotification(7L,"new@example.com",now)));
  doThrow(new IllegalStateException("database failure")).when(proofs).deleteExpired(any());worker.deliver();
  var ordered=inOrder(transactions,mail);ordered.verify(transactions).rollback(cleanupStatus);ordered.verify(mail).changed("new@example.com");verify(notifications).delete(any());verify(transactions,never()).commit(any());
 }
}
