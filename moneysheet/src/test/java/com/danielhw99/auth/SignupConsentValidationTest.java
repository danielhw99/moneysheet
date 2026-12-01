package com.danielhw99.auth;
import com.danielhw99.auth.dto.SignupInput;
import com.danielhw99.auth.service.*;
import com.danielhw99.auth.email.EmailVerificationService;
import com.danielhw99.user.repository.UserRepository;
import com.danielhw99.common.error.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class SignupConsentValidationTest {
 private static final String VERSION="2026-12-01";
 private SignupInput input(String privacyVersion,Boolean privacy,String termsVersion,Boolean terms,Boolean age) {
  return new SignupInput("new@example.com","Nick","valid password!",privacyVersion,privacy,"a".repeat(43),termsVersion,terms,age);
 }
 private void rejected(SignupInput input,String field) {
  var users=mock(UserRepository.class);var encoder=mock(PasswordEncoder.class);var proof=mock(EmailVerificationService.class);
  var service=new SignupService(users,encoder,new PasswordPolicy(),java.time.Clock.systemUTC(),VERSION,VERSION,proof);
  assertThatThrownBy(()->service.signup(input)).isInstanceOfSatisfying(ApiException.class,e->{
   assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION);
   assertThat(e.getFieldErrors()).extracting("field").containsExactly(field);
  });
  verifyNoInteractions(users,encoder,proof);
 }
 @Test void missingOrFalseAssertionsNeverConsumeProof() {
  for(Boolean flag:new Boolean[]{null,false}) {
   rejected(input(VERSION,flag,VERSION,true,true),"privacyAgreed");
   rejected(input(VERSION,true,VERSION,flag,true),"termsAgreed");
   rejected(input(VERSION,true,VERSION,true,flag),"ageConfirmed");
  }
 }
 @Test void absentBlankAndStaleVersionsNeverConsumeProof() {
  for(String version:new String[]{null,"","v1","2026-12-02"}) {
   rejected(input(version,true,VERSION,true,true),"privacyPolicyVersion");
   rejected(input(VERSION,true,version,true,true),"termsVersion");
  }
 }
 @Test void oldConstructorDoesNotInventNewConsent() {
  rejected(new SignupInput("new@example.com","Nick","valid password!",VERSION,true),"termsAgreed");
  rejected(new SignupInput("new@example.com","Nick","valid password!",VERSION,true,"a".repeat(43)),"termsAgreed");
 }
 @Test void dtoValidationRejectsNullOrFalseConfirmations() {
  try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()) {
   var validator=factory.getValidator();
   for(Boolean flag:new Boolean[]{null,false}) {
    assertThat(validator.validate(input(VERSION,flag,VERSION,flag,flag)))
     .extracting(v->v.getPropertyPath().toString()).contains("privacyAgreed","termsAgreed","ageConfirmed");
   }
   assertThat(validator.validate(input(VERSION,true,VERSION,true,true))).isEmpty();
  }
 }
}
