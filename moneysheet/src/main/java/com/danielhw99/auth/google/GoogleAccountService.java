package com.danielhw99.auth.google;
import java.util.UUID;
import java.time.Clock;
import com.danielhw99.user.repository.AvatarImageRepository;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import com.danielhw99.auth.email.EmailVerificationService;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.banner.security.AdminMembershipRepository;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import com.danielhw99.user.service.UserUniqueConflict;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class GoogleAccountService {
 private final UserRepository users;private final GoogleAccountRepository accounts;private final PasswordEncoder encoder;
 private final AuthRateLimiter limiter;private final RememberLoginService remember;private final EmailVerificationService verification;
 private final AdminMembershipRepository admins;private final AvatarImageRepository images;private final Clock clock;private final String terms;private final String privacy;
 public GoogleAccountService(UserRepository users,GoogleAccountRepository accounts,PasswordEncoder encoder,AuthRateLimiter limiter,
  RememberLoginService remember,EmailVerificationService verification,AdminMembershipRepository admins,AvatarImageRepository images,Clock clock,
  @Value("${moneysheet.auth.terms-version:2026-12-01}") String terms,@Value("${moneysheet.auth.privacy-policy-version:2026-12-01}") String privacy) {
  this.images=images;this.users=users;this.accounts=accounts;this.encoder=encoder;this.limiter=limiter;this.remember=remember;this.verification=verification;this.admins=admins;this.clock=clock;this.terms=terms;this.privacy=privacy;
 }
 public record Methods(String userId,boolean passwordEnabled,boolean googleLinked,String googleEmail) { }
 @Transactional public Methods methods(Long id){User user=require(id);var account=accounts.findByUserId(id);return new Methods(String.valueOf(user.getId()),user.hasPassword(),account.isPresent(),account.map(GoogleAccount::getEmail).orElse(null));}
 @Transactional public AuthPrincipal current(Long id,long version){User user=lock(id);if(user.getSessionVersion()!=version)throw new ApiException(ErrorCode.UNAUTHENTICATED);denyAdmin(user);return AuthPrincipal.from(user);}
 @Transactional public void checkStart(AuthPrincipal principal,String purpose,String password){
  User user=lock(principal.userId());if(user.getSessionVersion()!=principal.sessionVersion())throw new ApiException(ErrorCode.UNAUTHENTICATED);denyAdmin(user);
  if("link".equals(purpose)){confirm(user,password);if(accounts.existsByUserId(user.getId()))throw new ApiException(ErrorCode.CONFLICT);}
  else if(!accounts.existsByUserId(user.getId()))throw new ApiException(ErrorCode.CONFLICT);
 }
 @Transactional public AuthPrincipal signIn(GoogleIdentity identity){
  var account=accounts.findBySubject(identity.subject());if(account.isEmpty())return null;
  User user=lock(account.get().getUser().getId());denyAdmin(user);
  if(accounts.findByUserId(user.getId()).filter(value->value.getSubject().equals(identity.subject())).isEmpty())throw new ApiException(ErrorCode.INVALID_CREDENTIALS);return AuthPrincipal.from(user);
 }
 @Transactional(readOnly=true) public boolean emailExists(String email){return users.existsByEmailKey(email);}
 @Transactional public AuthPrincipal signup(GoogleIdentity identity,GoogleInputs.Signup input){
  if(!Boolean.TRUE.equals(input.termsAgreed())||!terms.equals(input.termsVersion())||!Boolean.TRUE.equals(input.privacyAgreed())||!privacy.equals(input.privacyPolicyVersion())||!Boolean.TRUE.equals(input.ageConfirmed()))throw new ApiException(ErrorCode.VALIDATION);
  String nickname=input.nickname()==null?"":input.nickname().strip();
  if(nickname.isEmpty()||nickname.codePointCount(0,nickname.length())>50)throw new ApiException(ErrorCode.VALIDATION);
  if(users.existsByEmailKey(identity.email()))throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
  if(accounts.findBySubject(identity.subject()).isPresent())throw new ApiException(ErrorCode.CONFLICT);
  if(users.countNicknameConflicts(nickname,0L)>0)throw UserUniqueConflict.nickname();
  if(!identity.authoritativeEmail())verification.consume(identity.email(),input.verificationToken());
  var now=LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);
  User user=new User(identity.email(),identity.email(),nickname,null,privacy,now);user.recordSignupConfirmations(terms,now);user.verifyEmail();user.initializePaymentMethods();
  try{users.saveAndFlush(user);}catch(DataIntegrityViolationException duplicate){throw UserUniqueConflict.translate(duplicate);}
  try{accounts.saveAndFlush(new GoogleAccount(user,identity));if(input.useGooglePhoto()&&identity.hasPhoto()){images.save(user.getId(),identity.photo());user.setAvatarVersion(UUID.randomUUID().toString().replace("-",""));}return AuthPrincipal.from(user);}
  catch(DataIntegrityViolationException duplicate){throw new ApiException(ErrorCode.CONFLICT);}
 }
 @Transactional public AuthPrincipal link(Long id,long version,GoogleIdentity identity){
  User user=lock(id);if(user.getSessionVersion()!=version)throw new ApiException(ErrorCode.UNAUTHENTICATED);denyAdmin(user);
  if(!user.hasPassword()||accounts.existsByUserId(id)||accounts.findBySubject(identity.subject()).isPresent())throw new ApiException(ErrorCode.CONFLICT);
  try{accounts.saveAndFlush(new GoogleAccount(user,identity));}catch(DataIntegrityViolationException duplicate){throw new ApiException(ErrorCode.CONFLICT);}
  user.invalidateSessions();remember.revokeAll(id);return AuthPrincipal.from(user);
 }
 @Transactional public AuthPrincipal reauthenticate(Long id,long version,GoogleIdentity identity){
  var principal=current(id,version);var account=accounts.findByUserId(id).orElseThrow(()->new ApiException(ErrorCode.INVALID_CREDENTIALS));
  if(!account.getSubject().equals(identity.subject()))throw new ApiException(ErrorCode.INVALID_CREDENTIALS);return principal;
 }
 @Transactional public void unlink(Long id,String password){
  User user=lock(id);denyAdmin(user);confirm(user,password);
  var account=accounts.findByUserId(id).orElseThrow(()->new ApiException(ErrorCode.CONFLICT));
  accounts.delete(account);accounts.flush();user.invalidateSessions();remember.revokeAll(id);
 }
 private void confirm(User user,String password){
  if(!user.hasPassword()||password==null||password.isEmpty()||password.codePointCount(0,password.length())>128)throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
  try(var attempt=limiter.beginAttempt(user.getEmailKey())){if(!encoder.matches(password,user.getPasswordHash())){attempt.failed();throw new ApiException(ErrorCode.INVALID_CREDENTIALS);}attempt.succeeded();}
 }
 private User require(Long id){return users.findById(id).filter(User::isEmailVerified).orElseThrow(()->new ApiException(ErrorCode.UNAUTHENTICATED));}
 private User lock(Long id){return users.findWithLockingById(id).filter(User::isEmailVerified).orElseThrow(()->new ApiException(ErrorCode.UNAUTHENTICATED));}
 private void denyAdmin(User user){if(admins.isActive(user.getId()))throw new ApiException(ErrorCode.FORBIDDEN);}
}
