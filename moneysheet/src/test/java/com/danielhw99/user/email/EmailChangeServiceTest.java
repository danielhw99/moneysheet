package com.danielhw99.user.email;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.danielhw99.auth.google.GoogleAccountService;
import com.danielhw99.auth.google.GoogleIdentity;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import java.time.*;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class EmailChangeServiceTest {
 final UserRepository users=mock(UserRepository.class);
 final EmailChangeRepository rows=mock(EmailChangeRepository.class);
 final PasswordEncoder encoder=mock(PasswordEncoder.class);
 final EmailChangeMailSender mail=mock(EmailChangeMailSender.class);
 final GoogleAccountService google=mock(GoogleAccountService.class);
 final RememberLoginService remember=mock(RememberLoginService.class);
 final EmailChangeNotificationRepository notifications=mock(EmailChangeNotificationRepository.class);
 final MutableClock clock=new MutableClock();
 final EmailChangeService service=new EmailChangeService(users,rows,encoder,mail,google,remember,notifications,new AuthRateLimiter(clock),clock);
 final User user=new User("old@example.com","old@example.com","Nick","password-hash","v1",LocalDateTime.now());
 final AuthPrincipal principal=new AuthPrincipal(7L,"old@example.com","Nick",0);
 EmailChangeVerification row; String code;
 @BeforeEach void setup(){
  ReflectionTestUtils.setField(user,"id",7L);user.verifyEmail();
  when(users.findWithLockingById(7L)).thenReturn(Optional.of(user));
  when(rows.findLockedByUserId(7L)).thenAnswer(i->Optional.ofNullable(row));
  when(rows.save(any())).thenAnswer(i->{row=i.getArgument(0);return row;});
  when(encoder.matches("current","password-hash")).thenReturn(true);
  when(encoder.encode(any())).thenAnswer(i->"hash:"+i.getArgument(0));
  when(encoder.matches(any(),startsWith("hash:"))).thenAnswer(i->("hash:"+i.getArgument(0)).equals(i.getArgument(1)));
  doAnswer(i->{code=i.getArgument(1);return null;}).when(mail).verification(any(),any());
 }
 EmailChangeService.Verified proof(){var sent=service.request(principal,"new@example.com","current",null);return service.confirm(principal,sent.challengeId(),code);}
 @Test void verifiedChangePreservesIdentityAndRevokesAllLogins(){
  var proof=proof();service.change(principal,"NEW@example.com",proof.verificationToken());
  assertThat(user.getId()).isEqualTo(7L);assertThat(user.getEmail()).isEqualTo("new@example.com");
  assertThat(user.getNickname()).isEqualTo("Nick");assertThat(user.getPasswordHash()).isEqualTo("password-hash");
  assertThat(user.isEmailVerified()).isTrue();assertThat(user.getSessionVersion()).isEqualTo(1);
  verify(remember).revokeAll(7L);verify(notifications,times(2)).save(any());assertThat(row.consumed).isTrue();
 }
 @Test void wrongPasswordNeverSends(){assertThatThrownBy(()->service.request(principal,"new@example.com","wrong",null)).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));verifyNoInteractions(mail);}
 @Test void duplicateAndSameAddressNeverSend(){
  assertThatThrownBy(()->service.request(principal,"OLD@example.com","current",null)).isInstanceOf(ApiException.class);
  when(users.existsByEmailKey("new@example.com")).thenReturn(true);
  assertThatThrownBy(()->service.request(principal,"new@example.com","current",null)).isInstanceOf(ApiException.class);verifyNoInteractions(mail);
 }
 @Test void proofCannotBeUsedForOtherAddressOrAccountVersion(){
  var proof=proof();assertThatThrownBy(()->service.change(principal,"other@example.com",proof.verificationToken())).isInstanceOf(ApiException.class);
  user.invalidateSessions();assertThatThrownBy(()->service.change(principal,"new@example.com",proof.verificationToken())).isInstanceOf(ApiException.class);
  assertThat(user.getEmail()).isEqualTo("old@example.com");verifyNoInteractions(remember,notifications);
 }
 @Test void proofExpiryDoesNotExtendOriginalChallenge(){var sent=service.request(principal,"new@example.com","current",null);clock.seconds(590);var proof=service.confirm(principal,sent.challengeId(),code);assertThat(proof.expiresAt()).isEqualTo(sent.expiresAt());clock.seconds(11);assertThatThrownBy(()->service.change(principal,"new@example.com",proof.verificationToken())).isInstanceOf(ApiException.class);}
 @Test void wrongAttemptsAreBounded(){var sent=service.request(principal,"new@example.com","current",null);for(int i=0;i<5;i++)assertThatThrownBy(()->service.confirm(principal,sent.challengeId(),"wrong")).isInstanceOf(ApiException.class);assertThatThrownBy(()->service.confirm(principal,sent.challengeId(),code)).isInstanceOf(ApiException.class);assertThat(row.attempts).isEqualTo(5);}
 @Test void reconfirmReplacesProofAndResendInvalidatesIt(){var sent=service.request(principal,"new@example.com","current",null);var first=service.confirm(principal,sent.challengeId(),code);var second=service.confirm(principal,sent.challengeId(),code);assertThatThrownBy(()->service.change(principal,"new@example.com",first.verificationToken())).isInstanceOf(ApiException.class);clock.seconds(61);service.request(principal,"new@example.com","current",null);assertThatThrownBy(()->service.change(principal,"new@example.com",second.verificationToken())).isInstanceOf(ApiException.class);}
 @Test void resendTooSoonIsLimited(){proof();assertThatThrownBy(()->service.request(principal,"new@example.com","current",null)).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.getErrorCode()).isEqualTo(ErrorCode.RATE_LIMITED));verify(mail,times(1)).verification(any(),any());}
 @Test void mailFailureDoesNotReturnProviderSecrets(){doThrow(new IllegalStateException("smtp secret")).when(mail).verification(any(),any());assertThatThrownBy(()->service.request(principal,"new@example.com","current",null)).isInstanceOf(ApiException.class).hasMessageNotContaining("smtp secret");}
 @Test void googleOnlyRequiresFreshLinkedIdentity(){ReflectionTestUtils.setField(user,"passwordHash",null);assertThatThrownBy(()->service.request(principal,"new@example.com",null,null)).isInstanceOf(ApiException.class);verifyNoInteractions(mail);}
 @Test void consumedOrMissingProofCannotChange(){proof();assertThatThrownBy(()->service.change(principal,"new@example.com",null)).isInstanceOf(ApiException.class);row.consumed=true;assertThatThrownBy(()->service.change(principal,"new@example.com","a".repeat(43))).isInstanceOf(ApiException.class);}
 static class MutableClock extends Clock {Instant value=Instant.parse("2026-12-11T00:00:00Z");void seconds(long n){value=value.plusSeconds(n);}public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}public Instant instant(){return value;}}
}
