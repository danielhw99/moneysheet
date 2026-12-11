package com.danielhw99.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.remember.RememberLoginToken;
import com.danielhw99.auth.remember.RememberProof;
import com.danielhw99.auth.remember.RememberTokenRepository;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class RememberEntryTest {
 private static final Instant ISSUED=Instant.parse("2026-12-01T00:00:00Z");
 private static final long DAYS=86400L;
 private final UserRepository users=mock(UserRepository.class);
 private final RememberTokenRepository tokens=mock(RememberTokenRepository.class);
 private final RememberProof proof=RememberProof.create();
 private User user;
 private RememberLoginToken row;
 @BeforeEach void prepare(){
  user=new User("entry@example.com","entry@example.com","Entry","hash","v1",LocalDateTime.ofInstant(ISSUED,ZoneOffset.UTC));user.verifyEmail();ReflectionTestUtils.setField(user,"id",1L);
  row=new RememberLoginToken(user,proof,ISSUED);
  when(users.findWithLockingById(1L)).thenReturn(Optional.of(user));
  when(users.findById(1L)).thenReturn(Optional.of(user));
  when(tokens.ownerId(any())).thenReturn(Optional.of(1L));
  when(tokens.findLocked(any())).thenReturn(Optional.of(row));
 }
 private RememberLoginService service(Instant now){return new RememberLoginService(users,tokens,Clock.fixed(now,ZoneOffset.UTC));}
 @Test void appEntryRestoreExtendsExpiryAndSurvivesAnotherServiceInstance(){
  var now=ISSUED.plusSeconds(20L*DAYS);
  var renewed=service(now).restore(proof.cookie(),true);
  assertThat(renewed.expiresAt()).isEqualTo(now.plusSeconds(30L*DAYS));
  assertThat(renewed.cookieValue()).isNotEqualTo(proof.cookie());
  assertThat(service(ISSUED.plusSeconds(35L*DAYS)).restore(renewed.cookieValue()).expiresAt()).isEqualTo(renewed.expiresAt());
 }
 @Test void currentSessionEntryRotatesOnlyItsMatchingProofAndExtendsThirtyDays(){
  var now=ISSUED.plusSeconds(20L*DAYS);var principal=AuthPrincipal.from(user).withRememberSelector(proof.selectorText());
  var result=service(now).enter(principal,proof.cookie());
  assertThat(result.principal().userId()).isEqualTo(1L);
  assertThat(result.expiresAt()).isEqualTo(now.plusSeconds(30L*DAYS));
  assertThat(result.cookieValue()).isNotEqualTo(proof.cookie());
  assertThatThrownBy(()->service(now.plusSeconds(1)).enter(principal,proof.cookie())).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
  assertThatThrownBy(()->service(now.plusSeconds(10)).enter(principal,proof.cookie())).isInstanceOf(ApiException.class);
 }
 @Test void missingOrOtherProofDoesNotReplaceTheBrowserCookieOrRenewCurrentSession(){
  var principal=AuthPrincipal.from(user).withRememberSelector(proof.selectorText());var now=ISSUED.plusSeconds(DAYS);
  assertThat(service(now).enter(principal,null).cookieValue()).isNull();
  assertThat(service(now).enter(principal,RememberProof.create().cookie()).cookieValue()).isNull();
  assertThat(row.expiresAt()).isEqualTo(ISSUED.plusSeconds(30L*DAYS));
  assertThat(service(now).enter(AuthPrincipal.from(user),proof.cookie()).cookieValue()).isNull();
 }
 @Test void entryNeverRevivesExpiredRevokedOrOldVersionProof(){
  var principal=AuthPrincipal.from(user).withRememberSelector(proof.selectorText());
  assertThatThrownBy(()->service(row.expiresAt()).restore(proof.cookie(),true)).isInstanceOf(ApiException.class);
  assertThatThrownBy(()->service(row.expiresAt()).enter(principal,proof.cookie())).isInstanceOf(ApiException.class);
  user.changePassword("changed");assertThatThrownBy(()->service(ISSUED).enter(principal,proof.cookie())).isInstanceOf(ApiException.class);
  row.revoke(ISSUED);assertThatThrownBy(()->service(ISSUED).restore(proof.cookie(),true)).isInstanceOf(ApiException.class);
 }
}
