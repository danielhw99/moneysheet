package com.danielhw99.user.email;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** At-least-once delivery; SMTP provider errors and recipients must never be logged. */
@Component
@ConditionalOnProperty(name="moneysheet.email-change.notifications.enabled",havingValue="true",matchIfMissing=true)
public class EmailChangeNotificationWorker {
 private static final Logger LOG=LoggerFactory.getLogger(EmailChangeNotificationWorker.class);
 private final EmailChangeNotificationRepository notifications;
 private final EmailChangeRepository proofs;
 private final EmailChangeMailSender mail;
 private final Clock clock;
 public EmailChangeNotificationWorker(EmailChangeNotificationRepository notifications,EmailChangeRepository proofs,EmailChangeMailSender mail,Clock clock){this.notifications=notifications;this.proofs=proofs;this.mail=mail;this.clock=clock;}
 @Scheduled(fixedDelay=60_000,initialDelay=60_000)
 @Transactional
 public void deliver(){
  var now=clock.instant();int expired=notifications.deleteExpired(now.minus(Duration.ofDays(7)));
  if(expired>0)LOG.warn("Expired email-change notification count: {}",expired);
  proofs.deleteExpired(now.minus(Duration.ofDays(1)));
  for(var row:notifications.findTop20ByNextAttemptAtLessThanEqualOrderByIdAsc(now)){
   try{mail.changed(row.recipient);}
   catch(RuntimeException failure){row.attempts=Math.min(30,row.attempts+1);row.nextAttemptAt=now.plusSeconds(Math.min(3600,60L<<Math.min(6,row.attempts-1)));LOG.warn("Email-change notification delivery deferred");continue;}
   notifications.delete(row);
  }
 }
}
