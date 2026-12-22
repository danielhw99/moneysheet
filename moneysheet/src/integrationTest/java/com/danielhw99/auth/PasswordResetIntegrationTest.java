package com.danielhw99.auth;

import com.danielhw99.auth.reset.PasswordResetService;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"spring.jpa.hibernate.ddl-auto=validate","spring.flyway.enabled=false","server.servlet.session.cookie.secure=false","spring.datasource.hikari.maximum-pool-size=1"})
@AutoConfigureMockMvc @Import(VerificationTestSupport.class)
@ContextConfiguration(initializers=AuthIntegrationTest.Database.class)
class PasswordResetIntegrationTest {
 @Autowired MockMvc mvc;
 @Autowired JsonMapper mapper;
 @Autowired UserRepository users;
 @Autowired PasswordEncoder encoder;
 @Autowired PasswordResetService reset;
 @Autowired RememberLoginService remember;
 @Autowired VerificationTestSupport.Mailbox mailbox;
 @Autowired JdbcTemplate jdbc;
 @Autowired PlatformTransactionManager transactionManager;
 static final String OLD="Old secret password!";
 static final String NEW="New secret password!";
 User user(){
  String name="reset"+UUID.randomUUID().toString().replace("-","").substring(0,12);
  var u=new User(name+"@example.com",name+"@example.com",name,encoder.encode(OLD),"v1",LocalDateTime.now());u.verifyEmail();return users.saveAndFlush(u);
 }
 PasswordResetService.Verified proof(User u){
  var sent=reset.request(u.getEmail());return reset.confirm(u.getEmail(),sent.challengeId(),mailbox.codes.get(u.getEmail()));
 }
 @Test void publicEndpointsRequireCsrf()throws Exception{
  for(String path:new String[]{"","/confirmations","/completion"}){
   mvc.perform(post("/api/v1/auth/password-resets"+path).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  }
 }
 @Test void anonymousApiFlowChangesPasswordAndInvalidatesEveryLogin()throws Exception{
  var u=user();
  var login=mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json").content(mapper.writeValueAsString(Map.of("email",u.getEmail(),"password",OLD,"rememberMe",true)))).andExpect(status().isOk()).andReturn();
  var session=(MockHttpSession)login.getRequest().getSession(false);
  var oldCookie=login.getResponse().getCookie("MS_REMEMBER");assertThat(oldCookie).isNotNull();
  var sent=mvc.perform(post("/api/v1/auth/password-resets").with(csrf()).contentType("application/json").content(mapper.writeValueAsString(Map.of("email",u.getEmail())))).andExpect(status().isOk()).andReturn();
  String challenge=mapper.readTree(sent.getResponse().getContentAsString()).get("challengeId").asText();
  var confirmation=mvc.perform(post("/api/v1/auth/password-resets/confirmations").with(csrf()).contentType("application/json").content(mapper.writeValueAsString(Map.of("email",u.getEmail(),"challengeId",challenge,"code",mailbox.codes.get(u.getEmail()))))).andExpect(status().isOk()).andReturn();
  String token=mapper.readTree(confirmation.getResponse().getContentAsString()).get("verificationToken").asText();
  mvc.perform(post("/api/v1/auth/password-resets/completion").with(csrf()).contentType("application/json").content(mapper.writeValueAsString(Map.of("email",u.getEmail(),"verificationToken",token,"newPassword",NEW)))).andExpect(status().isNoContent());
  var updated=users.findById(u.getId()).orElseThrow();
  assertThat(updated.getNickname()).isEqualTo(u.getNickname());assertThat(encoder.matches(NEW,updated.getPasswordHash())).isTrue();
  assertThat(updated.getSessionVersion()).isEqualTo(u.getSessionVersion()+1);
  mvc.perform(get("/api/v1/me").session(session)).andExpect(status().isUnauthorized());
  mvc.perform(post("/api/v1/auth/session").with(csrf()).cookie(oldCookie)).andExpect(status().isUnauthorized());
  mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json").content(mapper.writeValueAsString(Map.of("email",u.getEmail(),"password",OLD)))).andExpect(status().isUnauthorized());
  mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json").content(mapper.writeValueAsString(Map.of("email",u.getEmail(),"password",NEW)))).andExpect(status().isOk());
 }
 @Test void wrongCodeAttemptsCommitDespiteErrorAndStopTheCorrectCode(){
  var u=user();var sent=reset.request(u.getEmail());String correct=mailbox.codes.get(u.getEmail());String wrong=correct.equals("111111")?"222222":"111111";
  for(int i=0;i<5;i++)assertThatThrownBy(()->reset.confirm(u.getEmail(),sent.challengeId(),wrong)).isInstanceOf(com.danielhw99.common.error.ApiException.class);
  assertThat(jdbc.queryForObject("SELECT attempts FROM password_reset_challenges WHERE email_key=?",Integer.class,u.getEmail())).isEqualTo(5);
  assertThatThrownBy(()->reset.confirm(u.getEmail(),sent.challengeId(),correct)).isInstanceOf(com.danielhw99.common.error.ApiException.class);
 }
 @Test void concurrentDuplicateResetHasExactlyOneWinner()throws Exception{
  var u=user();var proof=proof(u);var start=new CountDownLatch(1);
  try(var executor=Executors.newFixedThreadPool(2)){
   var task=(java.util.concurrent.Callable<Boolean>)()->{start.await();try{reset.reset(u.getEmail(),proof.verificationToken(),NEW);return true;}catch(com.danielhw99.common.error.ApiException rejected){return false;}};
   var first=executor.submit(task);var second=executor.submit(task);start.countDown();
   assertThat(java.util.List.of(first.get(20,TimeUnit.SECONDS),second.get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
  }
  assertThat(users.findById(u.getId()).orElseThrow().getSessionVersion()).isEqualTo(u.getSessionVersion()+1);
 }
 @Test void googleOnlyAndMissingAccountsNeverGetRecoveryMailOrPassword()throws Exception{
  var u=user();jdbc.update("UPDATE users SET password_hash=NULL WHERE id=?",u.getId());
  for(String email:new String[]{u.getEmail(),"absent"+UUID.randomUUID()+"@example.com"}){
   mvc.perform(post("/api/v1/auth/password-resets").with(csrf()).contentType("application/json").content(mapper.writeValueAsString(Map.of("email",email)))).andExpect(status().isOk());
   assertThat(mailbox.codes).doesNotContainKey(email);
  }
  assertThat(users.findById(u.getId()).orElseThrow().hasPassword()).isFalse();
 }
 @Test void v23DoesNotAlterExistingUsersAndHasDurableRateLimits(){
  var u=user();var first=reset.request(u.getEmail());
  assertThat(first.challengeId()).hasSize(36);assertThat(users.findById(u.getId()).orElseThrow().getPasswordHash()).isEqualTo(u.getPasswordHash());
  assertThatThrownBy(()->reset.request(u.getEmail())).isInstanceOf(com.danielhw99.common.error.ApiException.class);
  assertThat(jdbc.queryForObject("SELECT request_count FROM password_reset_challenges WHERE email_key=?",Integer.class,u.getEmail())).isEqualTo(1);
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
 @Test void staleChallengeDoesNotSpendTheNewChallengesAttemptBudget(){
  var u=user();var old=reset.request(u.getEmail());
  jdbc.update("UPDATE password_reset_challenges SET sent_at=DATE_SUB(NOW(6),INTERVAL 61 SECOND) WHERE email_key=?",u.getEmail());
  var current=reset.request(u.getEmail());String correct=mailbox.codes.get(u.getEmail());
  for(int i=0;i<6;i++)assertThatThrownBy(()->reset.confirm(u.getEmail(),old.challengeId(),"000000")).isInstanceOf(com.danielhw99.common.error.ApiException.class);
  assertThat(jdbc.queryForObject("SELECT attempts FROM password_reset_challenges WHERE email_key=?",Integer.class,u.getEmail())).isZero();
  assertThat(reset.confirm(u.getEmail(),current.challengeId(),correct)).isNotNull();
 }

}
