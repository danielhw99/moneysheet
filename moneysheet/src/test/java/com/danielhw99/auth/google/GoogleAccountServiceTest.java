package com.danielhw99.auth.google;
import com.danielhw99.user.repository.AvatarImageRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import com.danielhw99.auth.email.EmailVerificationService;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.banner.security.AdminMembershipRepository;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
class GoogleAccountServiceTest {
 private final UserRepository users=mock(UserRepository.class);private final GoogleAccountRepository links=mock(GoogleAccountRepository.class);
 private final PasswordEncoder encoder=mock(PasswordEncoder.class);private final RememberLoginService remember=mock(RememberLoginService.class);
 private final EmailVerificationService verification=mock(EmailVerificationService.class);private final AdminMembershipRepository admins=mock(AdminMembershipRepository.class);
 private final AvatarImageRepository images=mock(AvatarImageRepository.class);
 private GoogleAccountService service;private User user;
 private final GoogleIdentity identity=new GoogleIdentity("google-subject","person@gmail.com",true);
 @BeforeEach void setup(){
  service=new GoogleAccountService(users,links,encoder,new AuthRateLimiter(Clock.systemUTC()),remember,verification,admins,images,Clock.systemUTC(),"2026-12-01","2026-12-01");
  user=new User("person@gmail.com","person@gmail.com","Name","hash","2026-12-01",LocalDateTime.now());ReflectionTestUtils.setField(user,"id",7L);user.verifyEmail();
  when(users.findById(7L)).thenReturn(Optional.of(user));when(users.findWithLockingById(7L)).thenReturn(Optional.of(user));
 }
 @Test void methodsBindsGoogleEmailToTheSameUserIdentifier(){
  var account=new GoogleAccount(user,identity);
  when(links.findByUserId(7L)).thenReturn(Optional.of(account));
  var methods=service.methods(7L);assertThat(methods.userId()).isEqualTo("7");assertThat(methods.googleEmail()).isEqualTo("person@gmail.com");assertThat(methods.googleLinked()).isTrue();
 }
 private GoogleInputs.Signup input(boolean age){return new GoogleInputs.Signup(" New Name ",true,"2026-12-01",true,"2026-12-01",age,null);}
 @Test void googleSignupHasNoPasswordAndKeepsAllConsentAndDefaultMethods(){
  when(users.saveAndFlush(any())).thenAnswer(call->{User value=call.getArgument(0);ReflectionTestUtils.setField(value,"id",8L);return value;});
  var principal=service.signup(identity,input(true));assertThat(principal.userId()).isEqualTo(8L);
  var capture=org.mockito.ArgumentCaptor.forClass(User.class);verify(users).saveAndFlush(capture.capture());var value=capture.getValue();
  assertThat(value.hasPassword()).isFalse();assertThat(value.isEmailVerified()).isTrue();assertThat(value.getAgeConfirmed()).isTrue();assertThat(value.getTermsVersion()).isEqualTo("2026-12-01");assertThat(value.getPaymentMethods()).hasSize(6);verifyNoInteractions(encoder,verification);
 }
 @Test void refusesMissingAgeAndDoesNotAutoLinkExistingEmail(){
  assertThatThrownBy(()->service.signup(identity,input(false))).isInstanceOf(ApiException.class);
  when(users.existsByEmailKey(identity.email())).thenReturn(true);assertThatThrownBy(()->service.signup(identity,input(true))).isInstanceOf(ApiException.class);
  verify(links,never()).saveAndFlush(any());verify(users,never()).saveAndFlush(any());
 }
 @Test void nonAuthoritativeThirdPartyEmailRequiresApplicationEmailProof(){
  org.mockito.Mockito.doThrow(new ApiException(com.danielhw99.common.error.ErrorCode.VALIDATION)).when(verification).consume("person@example.com",null);
  assertThatThrownBy(()->service.signup(new GoogleIdentity("other","person@example.com",false),input(true))).isInstanceOf(ApiException.class);verify(users,never()).saveAndFlush(any());
 }
 @Test void linkInvalidatesOtherSessionsAndRejectsDuplicateSubject(){
  var principal=service.link(7L,0,identity);assertThat(principal.sessionVersion()).isEqualTo(1);verify(remember).revokeAll(7L);verify(links).saveAndFlush(any());
  when(links.findBySubject(identity.subject())).thenReturn(Optional.of(new GoogleAccount(user,identity)));
  assertThatThrownBy(()->service.link(7L,1,identity)).isInstanceOf(ApiException.class);
 }
 @Test void reauthenticationRequiresSameSubjectAndVersion(){
  when(links.findByUserId(7L)).thenReturn(Optional.of(new GoogleAccount(user,identity)));
  assertThat(service.reauthenticate(7L,0,identity).userId()).isEqualTo(7L);
  assertThatThrownBy(()->service.reauthenticate(7L,1,identity)).isInstanceOf(ApiException.class);
  assertThatThrownBy(()->service.reauthenticate(7L,0,new GoogleIdentity("wrong","person@gmail.com",true))).isInstanceOf(ApiException.class);
 }
 @Test void signInRechecksTheLinkAfterAcquiringUserLock(){
  when(links.findBySubject(identity.subject())).thenReturn(Optional.of(new GoogleAccount(user,identity)));
  assertThatThrownBy(()->service.signIn(identity)).isInstanceOf(ApiException.class);
  when(links.findByUserId(7L)).thenReturn(Optional.of(new GoogleAccount(user,identity)));assertThat(service.signIn(identity).userId()).isEqualTo(7L);
 }
 @Test void lastLoginMethodAndAdminAccountsCannotBeLinkedOrUnlinked(){
  ReflectionTestUtils.setField(user,"passwordHash",null);assertThatThrownBy(()->service.unlink(7L,"anything")).isInstanceOf(ApiException.class);
  when(admins.isActive(7L)).thenReturn(true);assertThatThrownBy(()->service.link(7L,0,identity)).isInstanceOf(ApiException.class);verify(links,never()).delete(any());
 }
 @Test void onlyExplicitSignupChoicePersistsTheImportedPhoto(){
  when(users.saveAndFlush(any())).thenAnswer(call->{User value=call.getArgument(0);ReflectionTestUtils.setField(value,"id",8L);return value;});
  byte[] photo={1,2,3};var identityWithPhoto=new GoogleIdentity("new-sub","new@gmail.com",true,"Google Name",photo);
  var input=new GoogleInputs.Signup("Chosen Name",true,"2026-12-01",true,"2026-12-01",true,null,true);
  var principal=service.signup(identityWithPhoto,input);verify(images).save(8L,photo);assertThat(principal.profile().avatarUrl()).isNotNull();
 }
 @Test void existingProfileIsNeverOverwrittenByLinking(){
  user.setAvatarVersion("a".repeat(32));var withPhoto=new GoogleIdentity("new-sub","new@gmail.com",true,"Other Name",new byte[]{1});
  service.link(7L,0,withPhoto);assertThat(user.getNickname()).isEqualTo("Name");assertThat(user.getAvatarVersion()).isEqualTo("a".repeat(32));verifyNoInteractions(images);
 }
 @Test void decliningPhotoOrMissingPhotoDoesNotPersistAnImage(){
  when(users.saveAndFlush(any())).thenAnswer(call->{User value=call.getArgument(0);ReflectionTestUtils.setField(value,"id",8L);return value;});
  service.signup(new GoogleIdentity("new-sub","new@gmail.com",true,"Name",new byte[]{1}),input(true));
  service.signup(identity,new GoogleInputs.Signup("Name",true,"2026-12-01",true,"2026-12-01",true,null,true));verifyNoInteractions(images);
 }

 @Test void staleSubjectIsRejectedAndUserLockPrecedesTheCurrentLinkLock(){
  when(links.findBySubject(identity.subject())).thenReturn(Optional.of(new GoogleAccount(user,identity)));
  when(links.findByUserId(7L)).thenReturn(Optional.of(new GoogleAccount(user,new GoogleIdentity("replacement","other@gmail.com",true))));
  assertThatThrownBy(()->service.signIn(identity)).isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(com.danielhw99.common.error.ErrorCode.INVALID_CREDENTIALS);
  var order=org.mockito.Mockito.inOrder(users,links);order.verify(users).findWithLockingById(7L);order.verify(links).findByUserId(7L);
 }
 @Test void signupTranslatesOnlyUserUniqueConstraintsAndKeepsLinkConflictsGeneric(){
  for(String constraint:new String[]{"uq_users_email","uq_users_nickname_key"}){
   org.mockito.Mockito.doThrow(new org.springframework.dao.DataIntegrityViolationException("duplicate",new java.sql.SQLException("Duplicate entry 'fixture' for key 'users."+constraint+"'","23000",1062))).when(users).saveAndFlush(any());
   var error=org.assertj.core.api.Assertions.catchThrowableOfType(()->service.signup(identity,input(true)),ApiException.class);
   assertThat(error.getErrorCode()).isEqualTo(constraint.equals("uq_users_email")?com.danielhw99.common.error.ErrorCode.EMAIL_ALREADY_EXISTS:com.danielhw99.common.error.ErrorCode.CONFLICT);
   if(constraint.equals("uq_users_nickname_key"))assertThat(error.getFieldErrors()).extracting("field").containsExactly("nickname");
  }
  org.mockito.Mockito.reset(users);when(users.saveAndFlush(any())).thenAnswer(call->call.getArgument(0));
  org.mockito.Mockito.doThrow(new org.springframework.dao.DataIntegrityViolationException("link collision")).when(links).saveAndFlush(any());
  assertThatThrownBy(()->service.signup(identity,input(true))).isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(com.danielhw99.common.error.ErrorCode.CONFLICT);
 }
 @Test void currentPasswordUsesCodePointsRatherThanUtf16Units(){
  String password="😀".repeat(128);when(encoder.matches(password,"hash")).thenReturn(true);
  service.checkStart(com.danielhw99.auth.security.AuthPrincipal.from(user),"link",password);verify(encoder).matches(password,"hash");
  assertThatThrownBy(()->service.checkStart(com.danielhw99.auth.security.AuthPrincipal.from(user),"link",password+"😀")).isInstanceOf(ApiException.class);
 }

}
