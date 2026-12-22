package com.danielhw99.auth;

import com.danielhw99.auth.reset.PasswordResetService;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"spring.jpa.hibernate.ddl-auto=validate","spring.flyway.enabled=false","server.servlet.session.cookie.secure=false","spring.datasource.hikari.maximum-pool-size=1"})
@Import(VerificationTestSupport.class)
@ContextConfiguration(initializers=PasswordResetTestDatabase.class)
class PasswordResetSmtpIntegrationTest {
 @Autowired UserRepository users;
 @Autowired PasswordEncoder encoder;
 @Autowired PasswordResetService reset;
 @Autowired VerificationTestSupport.Mailbox mailbox;
 @Autowired JdbcTemplate jdbc;
 @Autowired PlatformTransactionManager transactionManager;
 User user(){
  String name="smtp"+UUID.randomUUID().toString().replace("-","").substring(0,12);
  var u=new User(name+"@example.com",name+"@example.com",name,encoder.encode("Old secret password!"),"v1",LocalDateTime.now());
  u.verifyEmail();return users.saveAndFlush(u);
 }
 @Test void delayedSmtpReleasesAccountLockAndTheOnlyPoolConnection()throws Exception{
  var u=user();var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
  mailbox.resetDeliveryHooks.put(u.getEmail(),()->{
   assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();entered.countDown();
   try{if(!release.await(15,TimeUnit.SECONDS))throw new IllegalStateException("test delivery timeout");}
   catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new IllegalStateException(interrupted);}
  });
  try(var executor=Executors.newFixedThreadPool(2)){
   var sending=executor.submit(()->reset.request(u.getEmail()));
   try{
    assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();
    var otherOperation=executor.submit(()->new TransactionTemplate(transactionManager).execute(status->{
     var locked=users.findWithLockingById(u.getId()).orElseThrow();
     assertThat(jdbc.queryForObject("SELECT code_hash FROM password_reset_challenges WHERE email_key=?",String.class,u.getEmail())).isNull();
     return locked.getId();
    }));
    assertThat(otherOperation.get(5,TimeUnit.SECONDS)).isEqualTo(u.getId());
   }finally{release.countDown();mailbox.resetDeliveryHooks.remove(u.getEmail());}
   var sent=sending.get(10,TimeUnit.SECONDS);
   assertThat(reset.confirm(u.getEmail(),sent.challengeId(),mailbox.codes.get(u.getEmail()))).isNotNull();
  }
 }
}
