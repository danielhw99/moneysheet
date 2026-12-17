
package com.danielhw99.auth;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.remember.RememberTokenRepository;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import com.danielhw99.common.error.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
class LogoutAllServiceTest {
 final UserRepository users=mock(UserRepository.class);
 final RememberTokenRepository tokens=mock(RememberTokenRepository.class);
 final Instant now=Instant.parse("2026-12-17T00:00:00Z");
 final RememberLoginService service=new RememberLoginService(users,tokens,Clock.fixed(now,ZoneOffset.UTC));
 User user(){
  var user=new User("owner@example.com","owner@example.com","Owner","hash","v1",LocalDateTime.now());
  user.verifyEmail();ReflectionTestUtils.setField(user,"id",1L);
  when(users.findWithLockingById(1L)).thenReturn(Optional.of(user));return user;
 }
 @Test void increasesVersionAndRevokesOnlyTheLockedOwner(){
  var user=user();var principal=AuthPrincipal.from(user);
  service.logoutAll(principal);
  assertThat(user.getSessionVersion()).isEqualTo(principal.sessionVersion()+1);
  assertThat(user.getEmail()).isEqualTo("owner@example.com");
  verify(users).findWithLockingById(1L);
  verify(tokens).revokeAll(1L,LocalDateTime.ofInstant(now,ZoneOffset.UTC));
 }
 @Test void rejectsStaleAndMissingPrincipalsWithoutRevoking(){
  var user=user();var stale=AuthPrincipal.from(user);user.invalidateSessions();
  assertThatThrownBy(()->service.logoutAll(stale)).isInstanceOf(ApiException.class);
  assertThatThrownBy(()->service.logoutAll(null)).isInstanceOf(ApiException.class);
  verifyNoInteractions(tokens);
 }
 @Test void rejectsMissingOrRevokedBoundRememberFamily(){
  var user=user();
  when(tokens.findLocked(any())).thenReturn(Optional.empty());
  var proof=com.danielhw99.auth.remember.RememberProof.create();
  assertThatThrownBy(()->service.logoutAll(AuthPrincipal.from(user).withRememberSelector(proof.selectorText()))).isInstanceOf(ApiException.class);
  assertThat(user.getSessionVersion()).isZero();
 }
}
