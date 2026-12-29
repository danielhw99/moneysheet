package com.danielhw99.user.email;

import com.danielhw99.auth.dto.LoginInput;
import jakarta.validation.Validator;
import com.danielhw99.auth.google.GoogleAccountService;
import com.danielhw99.auth.google.GoogleIdentity;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.security.ActiveAccount;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import com.danielhw99.user.service.UserUniqueConflict;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailChangeService {
 private final com.danielhw99.demo.DemoPolicy demo;
 @io.swagger.v3.oas.annotations.media.Schema(name="EmailChangeSent")
 public record Sent(String challengeId,Instant expiresAt,int resendAfterSeconds) { }
 @io.swagger.v3.oas.annotations.media.Schema(name="EmailChangeVerified")
 public record Verified(String verificationToken,Instant expiresAt) {@Override public String toString(){return "Verified[REDACTED]";}}
 private final UserRepository users;
 private final EmailChangeRepository rows;
 private final PasswordEncoder encoder;
 private final EmailChangeMailSender mail;
 private final GoogleAccountService google;
 private final RememberLoginService remember;
 private final EmailChangeNotificationRepository notifications;
 private final AuthRateLimiter limiter;
 private final Clock clock;
 private final Validator validator;
 private final SecureRandom random=new SecureRandom();
 public EmailChangeService(UserRepository users,EmailChangeRepository rows,PasswordEncoder encoder,EmailChangeMailSender mail,GoogleAccountService google,RememberLoginService remember,EmailChangeNotificationRepository notifications,AuthRateLimiter limiter,Clock clock,Validator validator,com.danielhw99.demo.DemoPolicy demo){this.demo=demo;this.users=users;this.rows=rows;this.encoder=encoder;this.mail=mail;this.google=google;this.remember=remember;this.notifications=notifications;this.limiter=limiter;this.clock=clock;this.validator=validator;}

 @Transactional
 public Sent request(AuthPrincipal principal,String newEmail,String password,GoogleIdentity identity){
  var user=lock(principal);verifyOwner(user,password,identity);String email=normalize(newEmail);checkAddress(user,email);
  var row=rows.findLockedByUserId(user.getId()).orElseGet(()->new EmailChangeVerification(user.getId()));var now=clock.instant();
  if(row.sentAt!=null&&now.isBefore(row.sentAt.plusSeconds(60)))limited(now,row.sentAt.plusSeconds(60));
  if(row.windowStartedAt==null||!now.isBefore(row.windowStartedAt.plusSeconds(3600))){row.windowStartedAt=now;row.requestCount=0;}
  if(row.requestCount>=10)limited(now,row.windowStartedAt.plusSeconds(3600));
  String code=String.format(Locale.ROOT,"%06d",random.nextInt(1_000_000));String codeHash=encoder.encode(code);
  try{mail.verification(email,code);}catch(RuntimeException failure){throw new ApiException(ErrorCode.INTERNAL_ERROR);}
  row.newEmail=email;row.previousEmail=user.getEmailKey();row.sessionVersion=user.getSessionVersion();row.challengeId=UUID.randomUUID().toString();
  row.codeHash=codeHash;row.expiresAt=now.plusSeconds(600);row.sentAt=now;row.requestCount++;row.attempts=0;row.consumed=false;row.proofHash=null;row.proofExpiresAt=null;
  rows.save(row);return new Sent(row.challengeId,row.expiresAt,60);
 }
 // The incorrect-code counter must survive the error response.
 @Transactional(noRollbackFor=ApiException.class)
 public Verified confirm(AuthPrincipal principal,String challengeId,String code){
  var user=lock(principal);var row=verification(user);var now=clock.instant();
  if(row.codeHash==null||row.attempts>=5||!Objects.equals(challengeId,row.challengeId)||!now.isBefore(row.expiresAt))throw invalidCode();
  if(code==null||!code.matches("[0-9]{6}")||!encoder.matches(code,row.codeHash)){row.attempts++;throw invalidCode();}
  byte[] bytes=new byte[32];random.nextBytes(bytes);String proof=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  row.proofHash=hash(proof);row.proofExpiresAt=row.expiresAt;return new Verified(proof,row.proofExpiresAt);
 }
 @Transactional
 public void change(AuthPrincipal principal,String newEmail,String proof){
  var user=lock(principal);var row=verification(user);String email=normalize(newEmail);
  if(proof==null||!proof.matches("[A-Za-z0-9_-]{43}")||!Objects.equals(row.newEmail,email)||row.proofHash==null||row.proofExpiresAt==null||!clock.instant().isBefore(row.proofExpiresAt)||!MessageDigest.isEqual(hash(proof).getBytes(StandardCharsets.US_ASCII),row.proofHash.getBytes(StandardCharsets.US_ASCII)))throw invalidProof();
  checkAddress(user,email);String previous=user.getEmail();user.changeEmail(email);
  try{users.flush();}catch(DataIntegrityViolationException conflict){throw UserUniqueConflict.translate(conflict);}
  row.consumed=true;row.codeHash=null;row.proofHash=null;remember.revokeAll(user.getId());
  notifications.save(new EmailChangeNotification(user.getId(),previous,clock.instant()));notifications.save(new EmailChangeNotification(user.getId(),email,clock.instant()));
 }
 private User lock(AuthPrincipal principal){
  var user=ActiveAccount.requireCurrent(users.findWithLockingById(principal.userId()).orElseThrow(()->new ApiException(ErrorCode.UNAUTHENTICATED)));
  if(!user.isEmailVerified()||user.getSessionVersion()!=principal.sessionVersion())throw new ApiException(ErrorCode.UNAUTHENTICATED);
  demo.requireAllowed(user.getId());
  return user;
 }
 private void verifyOwner(User user,String password,GoogleIdentity identity){
  if(!user.hasPassword()){
   if(identity==null)throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
   google.reauthenticate(user.getId(),user.getSessionVersion(),identity);return;
  }
  if(password==null||password.isEmpty()||password.codePointCount(0,password.length())>128)throw new ApiException(ErrorCode.VALIDATION);
  try(var attempt=limiter.beginAttempt(user.getEmailKey())){if(!encoder.matches(password,user.getPasswordHash())){attempt.failed();throw new ApiException(ErrorCode.INVALID_CREDENTIALS);}attempt.succeeded();}
 }
 private EmailChangeVerification verification(User user){
  var row=rows.findLockedByUserId(user.getId()).orElseThrow(EmailChangeService::invalidProof);
  if(row.consumed||row.sessionVersion!=user.getSessionVersion()||!Objects.equals(row.previousEmail,user.getEmailKey()))throw invalidProof();return row;
 }
 private void checkAddress(User user,String email){
  if(email.equals(user.getEmailKey()))throw new ApiException(ErrorCode.VALIDATION,"newEmail","현재와 다른 이메일 주소를 입력해 주세요.");
  if(users.existsByEmailKey(email))throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
 }
 private String normalize(String email){
  String normalized=email==null?null:email.strip().toLowerCase(Locale.ROOT);
  if(!validator.validateValue(LoginInput.class,"email",normalized).isEmpty())throw new ApiException(ErrorCode.VALIDATION,"newEmail","올바른 이메일 주소를 입력해 주세요.");
  return normalized;
 }
 private static void limited(Instant now,Instant until){throw new ApiException(ErrorCode.RATE_LIMITED,Math.max(1,Duration.between(now,until).toSeconds()+1));}
 private static ApiException invalidCode(){return new ApiException(ErrorCode.VALIDATION,"code","인증번호가 올바르지 않거나 만료됐어요. 새 번호를 요청해 주세요.");}
 private static ApiException invalidProof(){return new ApiException(ErrorCode.VALIDATION,"verificationToken","본인 확인과 새 이메일 인증을 다시 진행해 주세요.");}
 private static String hash(String token){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
}
