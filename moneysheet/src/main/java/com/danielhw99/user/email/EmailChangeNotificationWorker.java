package com.danielhw99.user.email;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** At-least-once delivery; SMTP provider errors and recipients must never be logged. */
@Component
@ConditionalOnProperty(name="moneysheet.email-change.notifications.enabled",havingValue="true",matchIfMissing=true)
public class EmailChangeNotificationWorker {
 private static final Logger LOG=LoggerFactory.getLogger(EmailChangeNotificationWorker.class);
 private final EmailChangeNotificationRepository notifications;
 private final EmailChangeRepository proofs;
 private final EmailChangeMailSender mail;
 private final Clock clock;
 private final TransactionTemplate cleanup;
 public EmailChangeNotificationWorker(EmailChangeNotificationRepository notifications,EmailChangeRepository proofs,EmailChangeMailSender mail,Clock clock,PlatformTransactionManager transactions){this.notifications=notifications;this.proofs=proofs;this.mail=mail;this.clock=clock;cleanup=new TransactionTemplate(transactions);cleanup.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);}
 @Scheduled(fixedDelay=60_000,initialDelay=60_000)
 @Transactional
 public void deliver(){
  var now=clock.instant();
  // Commit proof deletion before SMTP; a cleanup failure must not roll back notification delivery.
  try{cleanup.executeWithoutResult(status->proofs.deleteExpired(now.minus(Duration.ofDays(1))));}
  catch(RuntimeException failure){LOG.warn("Expired email-change proof cleanup deferred");}
  int expired=notifications.deleteExpired(now.minus(Duration.ofDays(7)));
  if(expired>0)LOG.warn("Expired email-change notification count: {}",expired);
  for(var row:notifications.findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(now)){
   try{mail.changed(row.recipient);}
   catch(RuntimeException failure){row.attempts=Math.min(30,row.attempts+1);row.nextAttemptAt=now.plusSeconds(Math.min(3600,60L<<Math.min(6,row.attempts-1)));LOG.warn("Email-change notification delivery deferred");continue;}
   notifications.delete(row);
  }
 }
}
