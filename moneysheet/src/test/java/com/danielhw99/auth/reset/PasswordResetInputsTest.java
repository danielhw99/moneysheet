package com.danielhw99.auth.reset;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class PasswordResetInputsTest {
 @Test void trimsAndNormalizesAddressesBeforeValidation(){
  try(var factory=Validation.buildDefaultValidatorFactory()){
   var input=new PasswordResetInputs.Request(" Person@Example.COM ");
   assertThat(input.email()).isEqualTo("person@example.com");
   assertThat(factory.getValidator().validate(input)).isEmpty();
  }
 }
 @Test void rejectsMalformedChallengesCodesAndProofs(){
  try(var factory=Validation.buildDefaultValidatorFactory()){
   var validator=factory.getValidator();
   assertThat(validator.validate(new PasswordResetInputs.Confirmation("person@example.com","-".repeat(36),"123456"))).isNotEmpty();
   assertThat(validator.validate(new PasswordResetInputs.Confirmation("person@example.com","11111111-1111-4111-8111-111111111111","１２３４５６"))).isNotEmpty();
   assertThat(validator.validate(new PasswordResetInputs.Reset("person@example.com","bad","DifferentPassword1"))).isNotEmpty();
  }
 }
 @Test void acceptsTheSameCodePointPasswordBoundaryAsSignup(){
  try(var factory=Validation.buildDefaultValidatorFactory()){
   assertThat(factory.getValidator().validate(new PasswordResetInputs.Reset("person@example.com","a".repeat(43),"😀".repeat(20)))).isEmpty();
   assertThat(factory.getValidator().validate(new PasswordResetInputs.Reset("person@example.com","a".repeat(43),"😀".repeat(21)))).isNotEmpty();
  }
 }
 @Test void inputsDoNotExposeSecretsInToString(){
  assertThat(new PasswordResetInputs.Reset("person@example.com","a".repeat(43),"PrivatePassword").toString()).doesNotContain("person","PrivatePassword","aaaa");
 }
}
