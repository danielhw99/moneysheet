package com.danielhw99.auth.reset;

import com.danielhw99.auth.dto.LoginInput;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.service.PasswordPolicy;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PasswordResetService {
 private final com.danielhw99.demo.DemoPolicy demo;
 public record Sent(String challengeId,Instant expiresAt,int resendAfterSeconds) { }
 public record Verified(String verificationToken,Instant expiresAt) {
  @Override public String toString(){return "PasswordResetVerified[REDACTED]";}
 }
 private final PasswordResetRepository rows;
 private final UserRepository users;
 private final PasswordEncoder encoder;
 private final PasswordPolicy policy;
 private final PasswordResetMailSender mail;
 private final RememberLoginService remember;
 private final Clock clock;
 private final Validator validator;
 private final TransactionTemplate transactions;
 private record Delivery(Sent sent,String email,String code,String codeHash) {
  @Override public String toString(){return "PasswordResetDelivery[REDACTED]";}
 }
 private final SecureRandom random=new SecureRandom();
 public PasswordResetService(PasswordResetRepository rows,UserRepository users,PasswordEncoder encoder,PasswordPolicy policy,
   PasswordResetMailSender mail,RememberLoginService remember,Clock clock,Validator validator,PlatformTransactionManager transactionManager,com.danielhw99.demo.DemoPolicy demo){this.demo=demo;
  this.rows=rows;this.users=users;this.encoder=encoder;this.policy=policy;this.mail=mail;this.remember=remember;this.clock=clock;this.validator=validator;
  transactions=new TransactionTemplate(transactionManager);transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
 }
 // Every operation locks the account before the purpose-specific verification row.
 private User account(String email){
  return users.findIdByEmailKey(email).flatMap(users::findWithLockingById)
   .filter(value->Objects.equals(value.getEmailKey(),email)&&value.isEmailVerified()).orElse(null);
 }
 private String email(String value){
  String normalized=PasswordResetInputs.normalize(value);
  if(!validator.validateValue(LoginInput.class,"email",normalized).isEmpty())throw new ApiException(ErrorCode.VALIDATION);
  return normalized;
 }
 @Transactional(propagation=Propagation.NOT_SUPPORTED)
 public Sent request(String rawEmail){
  String email=email(rawEmail);
  var delivery=Objects.requireNonNull(transactions.execute(status->prepare(email)));
  if(delivery.code()!=null){
   try{mail.verification(email,delivery.code());}
   catch(RuntimeException unavailable){
    org.slf4j.LoggerFactory.getLogger(PasswordResetService.class).warn("Password recovery delivery unavailable");
    return delivery.sent();
   }
   transactions.executeWithoutResult(status->activate(delivery));
  }
  return delivery.sent();
 }
 private Delivery prepare(String email){
  var user=account(email);
  rows.ensure(email);var row=rows.findLockedByEmailKey(email).orElseThrow();var now=clock.instant();
  if(row.sentAt!=null&&now.isBefore(row.sentAt.plusSeconds(60)))limited(now,row.sentAt.plusSeconds(60));
  if(row.windowStartedAt==null||!now.isBefore(row.windowStartedAt.plusSeconds(3600))){row.windowStartedAt=now;row.requestCount=0;}
  if(row.requestCount>=10)limited(now,row.windowStartedAt.plusSeconds(3600));
  String code=String.format(java.util.Locale.ROOT,"%06d",random.nextInt(1_000_000));
  // Hash even for unknown / Google-only accounts. Do not expose eligibility in the response.
  String codeHash=encoder.encode(code);
  row.userId=user==null?null:user.getId();row.sessionVersion=user==null?null:user.getSessionVersion();
  row.challengeId=UUID.randomUUID().toString();row.expiresAt=now.plusSeconds(600);row.sentAt=now;row.requestCount++;
  row.attempts=0;row.consumed=false;row.proofHash=null;row.codeHash=null;
  boolean send=user!=null&&user.hasPassword()&&!demo.blocked(user.getId());
  return new Delivery(new Sent(row.challengeId,row.expiresAt,60),email,send?code:null,send?codeHash:null);
 }
 private void activate(Delivery delivery){
  var user=account(delivery.email());var row=rows.findLockedByEmailKey(delivery.email()).orElse(null);
  // SMTP ran after reservation commit. Never activate a replaced, expired or revoked challenge.
  if(row!=null&&Objects.equals(row.challengeId,delivery.sent().challengeId())&&eligible(row,user)
    &&!row.consumed&&row.expiresAt!=null&&clock.instant().isBefore(row.expiresAt))row.codeHash=delivery.codeHash();
 }
 @Transactional(noRollbackFor=ApiException.class)
 public Verified confirm(String rawEmail,String challengeId,String code){
  String email=email(rawEmail);var user=account(email);var row=rows.findLockedByEmailKey(email).orElseThrow(PasswordResetService::invalid);
  if(row.consumed||row.attempts>=5||row.expiresAt==null||!clock.instant().isBefore(row.expiresAt))throw invalid();
  // Stale screens must not spend the current challenge's wrong-code budget.
  if(!Objects.equals(row.challengeId,challengeId))throw invalid();
  if(!eligible(row,user)||row.codeHash==null||code==null||!code.matches("[0-9]{6}")||!encoder.matches(code,row.codeHash)){
   row.attempts++;throw invalid();
  }
  byte[] bytes=new byte[32];random.nextBytes(bytes);String proof=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  row.proofHash=hash(proof);
  return new Verified(proof,row.expiresAt);
 }
 @Transactional
 public void reset(String rawEmail,String proof,String newPassword){
  String email=email(rawEmail);policy.validate(newPassword);
  var user=account(email);var row=rows.findLockedByEmailKey(email).orElseThrow(PasswordResetService::invalid);
  if(!eligible(row,user)||row.consumed||row.expiresAt==null||!clock.instant().isBefore(row.expiresAt)||row.proofHash==null
    ||proof==null||!proof.matches("[A-Za-z0-9_-]{43}")||!MessageDigest.isEqual(hash(proof).getBytes(StandardCharsets.US_ASCII),row.proofHash.getBytes(StandardCharsets.US_ASCII)))throw invalid();
  user.changePassword(encoder.encode(newPassword));remember.revokeAll(user.getId());
  row.consumed=true;row.codeHash=null;row.proofHash=null;
 }
 private boolean eligible(PasswordResetChallenge row,User user){
  return user!=null&&user.hasPassword()&&Objects.equals(row.userId,user.getId())&&Objects.equals(row.sessionVersion,user.getSessionVersion())&&!demo.blocked(user.getId());
 }
 @Scheduled(fixedDelay=3_600_000,initialDelay=3_600_000)
 @Transactional public void purgeExpired(){rows.deleteExpired(clock.instant().minus(Duration.ofDays(1)));}
 private static void limited(Instant now,Instant until){throw new ApiException(ErrorCode.RATE_LIMITED,Math.max(1,Duration.between(now,until).toSeconds()+1));}
 private static ApiException invalid(){return new ApiException(ErrorCode.VALIDATION,"verificationToken","인증 정보가 올바르지 않거나 만료됐어요. 새 인증번호를 요청해 주세요.");}
 private static String hash(String value){
  try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
  catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
 }
}
