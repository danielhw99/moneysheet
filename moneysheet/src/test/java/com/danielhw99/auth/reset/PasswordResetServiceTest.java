package com.danielhw99.auth.reset;

import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.service.PasswordPolicy;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import jakarta.validation.Validation;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class PasswordResetServiceTest {
 final PasswordResetRepository rows=mock(PasswordResetRepository.class);
 final UserRepository users=mock(UserRepository.class);
 final PasswordEncoder encoder=mock(PasswordEncoder.class);
 final PasswordResetMailSender mail=mock(PasswordResetMailSender.class);
 final RememberLoginService remember=mock(RememberLoginService.class);
 final MutableClock clock=new MutableClock();
 final User user=new User("person@example.com","person@example.com","Fixture","old-hash","v1",LocalDateTime.now());
 final PasswordResetChallenge row=new PasswordResetChallenge("person@example.com");
 final PlatformTransactionManager transactions=mock(PlatformTransactionManager.class);
 final AtomicBoolean inTransaction=new AtomicBoolean();
 final com.danielhw99.demo.DemoPolicy demo=mock(com.danielhw99.demo.DemoPolicy.class);
 final PasswordResetService service=new PasswordResetService(rows,users,encoder,new PasswordPolicy(),mail,remember,clock,Validation.buildDefaultValidatorFactory().getValidator(),transactions,demo);
 String code;
 @BeforeEach void setup(){
  when(transactions.getTransaction(any())).thenAnswer(i->{inTransaction.set(true);return new SimpleTransactionStatus();});
  doAnswer(i->{inTransaction.set(false);return null;}).when(transactions).commit(any());
  doAnswer(i->{inTransaction.set(false);return null;}).when(transactions).rollback(any());
  ReflectionTestUtils.setField(user,"id",7L);user.verifyEmail();
  when(users.findIdByEmailKey("person@example.com")).thenReturn(Optional.of(7L));
  when(users.findWithLockingById(7L)).thenReturn(Optional.of(user));
  when(rows.findLockedByEmailKey(anyString())).thenReturn(Optional.of(row));
  when(encoder.encode(anyString())).thenAnswer(i->"hash:"+i.getArgument(0));
  when(encoder.matches(anyString(),anyString())).thenAnswer(i->("hash:"+i.getArgument(0)).equals(i.getArgument(1)));
  doAnswer(i->{code=i.getArgument(1);return null;}).when(mail).verification(anyString(),anyString());
 }
 PasswordResetService.Verified proof(){
  var sent=service.request(" Person@Example.com ");
  return service.confirm("person@example.com",sent.challengeId(),code);
 }
 @Test void blockedRequestKeepsAnonymousResponseAndCooldown(){
  when(demo.blocked(7L)).thenReturn(true);
  var sent=service.request(user.getEmail());
  assertThat(sent.resendAfterSeconds()).isEqualTo(60);
  assertThat(row.codeHash).isNull();
  verifyNoInteractions(mail);
  assertThatThrownBy(()->service.request(user.getEmail())).isInstanceOf(ApiException.class)
   .extracting("errorCode").isEqualTo(ErrorCode.RATE_LIMITED);
 }
 @Test void blockingAfterVerificationRejectsOldProofWithoutDisclosingPolicy(){
  var token=proof().verificationToken();
  when(demo.blocked(7L)).thenReturn(true);
  assertThatThrownBy(()->service.reset(user.getEmail(),token,"DifferentSecret123"))
   .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.VALIDATION);
  assertThat(user.getPasswordHash()).isEqualTo("old-hash");
  verifyNoInteractions(remember);
 }
 @Test void changesOnlyPasswordAndRevokesAllRememberFamilies(){
  var verified=proof();service.reset("person@example.com",verified.verificationToken(),"DifferentSecret123");
  assertThat(user.getPasswordHash()).isEqualTo("hash:DifferentSecret123");assertThat(user.getSessionVersion()).isEqualTo(1);
  assertThat(user.getId()).isEqualTo(7L);assertThat(user.getEmail()).isEqualTo("person@example.com");assertThat(user.getNickname()).isEqualTo("Fixture");
  verify(remember).revokeAll(7L);assertThat(row.consumed).isTrue();assertThat(row.codeHash).isNull();assertThat(row.proofHash).isNull();
 }
 @Test void doesNotPersistRawCodeOrProof(){
  var verified=proof();assertThat(row.codeHash).isNotEqualTo(code);assertThat(row.proofHash).hasSize(64).isNotEqualTo(verified.verificationToken());
  assertThat(verified.toString()).doesNotContain(verified.verificationToken());
 }
 @Test void cannotReuseProof(){
  var verified=proof();service.reset("person@example.com",verified.verificationToken(),"DifferentSecret123");
  assertThatThrownBy(()->service.reset("person@example.com",verified.verificationToken(),"SecondSecret123")).isInstanceOf(ApiException.class);
  verify(remember,times(1)).revokeAll(7L);
 }
 @Test void wrongProofDoesNotChangePassword(){
  proof();assertThatThrownBy(()->service.reset("person@example.com","z".repeat(43),"DifferentSecret123")).isInstanceOf(ApiException.class);
  assertThat(user.getPasswordHash()).isEqualTo("old-hash");verifyNoInteractions(remember);
 }
 @Test void rejectsExpiredCodeAndProofWithoutExtendingLifetime(){
  var verified=proof();assertThat(verified.expiresAt()).isEqualTo(row.expiresAt);clock.advance(600);
  assertThatThrownBy(()->service.confirm("person@example.com",row.challengeId,code)).isInstanceOf(ApiException.class);
  assertThatThrownBy(()->service.reset("person@example.com",verified.verificationToken(),"DifferentSecret123")).isInstanceOf(ApiException.class);
  verifyNoInteractions(remember);
 }
 @Test void resendInvalidatesOldChallengeAndProof(){
  var verified=proof();String old=row.challengeId;clock.advance(60);service.request("person@example.com");
  assertThat(row.proofHash).isNull();assertThat(row.challengeId).isNotEqualTo(old);
  assertThatThrownBy(()->service.confirm("person@example.com",old,code)).isInstanceOf(ApiException.class);
  assertThatThrownBy(()->service.reset("person@example.com",verified.verificationToken(),"DifferentSecret123")).isInstanceOf(ApiException.class);
 }
 @Test void secondConfirmationReplacesThePreviousProof(){
  var first=proof();var second=service.confirm("person@example.com",row.challengeId,code);
  assertThatThrownBy(()->service.reset("person@example.com",first.verificationToken(),"DifferentSecret123")).isInstanceOf(ApiException.class);
  service.reset("person@example.com",second.verificationToken(),"DifferentSecret123");
 }
 @Test void fiveWrongCodesExhaustChallenge(){
  var sent=service.request("person@example.com");String correct=code;String wrong=correct.equals("111111")?"222222":"111111";
  for(int i=0;i<5;i++)assertThatThrownBy(()->service.confirm("person@example.com",sent.challengeId(),wrong)).isInstanceOf(ApiException.class);
  assertThat(row.attempts).isEqualTo(5);
  assertThatThrownBy(()->service.confirm("person@example.com",sent.challengeId(),correct)).isInstanceOf(ApiException.class);
 }
 @Test void unknownAndGoogleOnlyAccountsHaveSameResponseAndNoMail(){
  when(users.findIdByEmailKey(anyString())).thenReturn(Optional.empty());
  var unknown=service.request("person@example.com");assertThat(unknown.resendAfterSeconds()).isEqualTo(60);
  clock.advance(60);when(users.findIdByEmailKey(anyString())).thenReturn(Optional.of(7L));ReflectionTestUtils.setField(user,"passwordHash",null);
  var google=service.request("person@example.com");
  assertThat(google.challengeId()).hasSize(36);assertThat(row.codeHash).isNull();assertThat(row.proofHash).isNull();
  assertThatThrownBy(()->service.confirm("person@example.com",google.challengeId(),"123456")).isInstanceOf(ApiException.class);
  verifyNoInteractions(mail,remember);assertThat(user.hasPassword()).isFalse();
 }
 @Test void smtpFailureHasGenericSuccessAndLeavesNoUsableCode(){
  doThrow(new IllegalStateException("sensitive")).when(mail).verification(anyString(),anyString());
  var sent=service.request("person@example.com");assertThat(sent.challengeId()).hasSize(36);assertThat(row.codeHash).isNull();
  assertThatThrownBy(()->service.confirm("person@example.com",sent.challengeId(),code)).isInstanceOf(ApiException.class);
 }
 @Test void cooldownAndHourlyLimitsApply(){
  service.request("person@example.com");
  assertThatThrownBy(()->service.request("person@example.com")).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.getErrorCode()).isEqualTo(ErrorCode.RATE_LIMITED));
  for(int i=1;i<10;i++){clock.advance(60);service.request("person@example.com");}
  clock.advance(60);assertThatThrownBy(()->service.request("person@example.com")).isInstanceOf(ApiException.class);
 }
 @Test void passwordChangeOrLogoutInvalidatesEarlierRecovery(){
  var verified=proof();user.invalidateSessions();
  assertThatThrownBy(()->service.reset("person@example.com",verified.verificationToken(),"DifferentSecret123")).isInstanceOf(ApiException.class);verifyNoInteractions(remember);
 }
 @Test void accountReplacementWithSameEmailCannotReuseProof(){
  var verified=proof();ReflectionTestUtils.setField(user,"id",8L);when(users.findIdByEmailKey(anyString())).thenReturn(Optional.of(8L));when(users.findWithLockingById(8L)).thenReturn(Optional.of(user));
  assertThatThrownBy(()->service.reset("person@example.com",verified.verificationToken(),"DifferentSecret123")).isInstanceOf(ApiException.class);
 }
 @Test void renamedOrDeletedOrUnverifiedAccountsCannotUseProof(){
  var verified=proof();when(users.findWithLockingById(7L)).thenReturn(Optional.empty());
  assertThatThrownBy(()->service.reset("person@example.com",verified.verificationToken(),"DifferentSecret123")).isInstanceOf(ApiException.class);
  when(users.findWithLockingById(7L)).thenReturn(Optional.of(user));ReflectionTestUtils.setField(user,"emailVerified",false);
  assertThatThrownBy(()->service.reset("person@example.com",verified.verificationToken(),"DifferentSecret123")).isInstanceOf(ApiException.class);
 }
 @Test void weakPasswordDoesNotConsumeValidProof(){
  var verified=proof();assertThatThrownBy(()->service.reset("person@example.com",verified.verificationToken(),"short")).isInstanceOf(ApiException.class);
  assertThat(row.consumed).isFalse();service.reset("person@example.com",verified.verificationToken(),"DifferentSecret123");
 }
 @Test void smtpRunsAfterCommitWithoutTransactionAndCodeActivatesOnlyAfterDelivery(){
  doAnswer(i->{assertThat(inTransaction).isFalse();assertThat(row.codeHash).isNull();code=i.getArgument(1);return null;}).when(mail).verification(anyString(),anyString());
  var sent=service.request("person@example.com");
  assertThat(row.codeHash).isEqualTo("hash:"+code);verify(transactions,times(2)).commit(any());
  assertThat(service.confirm("person@example.com",sent.challengeId(),code)).isNotNull();
 }
 @Test void aReplacedChallengeCannotBeActivatedByAnOlderDelivery(){
  doAnswer(i->{row.challengeId=UUID.randomUUID().toString();row.codeHash="newer-hash";return null;}).when(mail).verification(anyString(),anyString());
  var sent=service.request("person@example.com");assertThat(row.challengeId).isNotEqualTo(sent.challengeId());assertThat(row.codeHash).isEqualTo("newer-hash");
 }
 @Test void revokedAccountCannotActivateCodeAfterDelivery(){
  doAnswer(i->{user.invalidateSessions();return null;}).when(mail).verification(anyString(),anyString());
  service.request("person@example.com");assertThat(row.codeHash).isNull();
 }
 @Test void expiredDeliveryCannotActivateItsCode(){
  doAnswer(i->{clock.advance(600);return null;}).when(mail).verification(anyString(),anyString());
  service.request("person@example.com");assertThat(row.codeHash).isNull();
 }
 @Test void staleChallengeFailuresDoNotExhaustTheCurrentCode(){
  var old=service.request("person@example.com");clock.advance(60);var current=service.request("person@example.com");String correct=code;
  for(int i=0;i<6;i++)assertThatThrownBy(()->service.confirm("person@example.com",old.challengeId(),"000000")).isInstanceOf(ApiException.class);
  assertThat(row.attempts).isZero();assertThat(service.confirm("person@example.com",current.challengeId(),correct)).isNotNull();
 }
 static final class MutableClock extends Clock {
  Instant value=Instant.parse("2026-12-22T00:00:00Z");
  void advance(long seconds){value=value.plusSeconds(seconds);}
  @Override public ZoneId getZone(){return ZoneId.of("UTC");}
  @Override public Clock withZone(ZoneId zone){return this;}
  @Override public Instant instant(){return value;}
 }
}
