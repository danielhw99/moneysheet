package com.danielhw99.auth.google;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;

class GoogleInputsTest {
 @Test void omittedPhotoChoiceEqualsFalseAndExplicitTrueStaysTrue(){
  var mapper=JsonMapper.builder().build();
  var omitted=mapper.readValue("{\"nickname\":\"Name\"}",GoogleInputs.Signup.class);
  var no=mapper.readValue("{\"nickname\":\"Name\",\"useGooglePhoto\":false}",GoogleInputs.Signup.class);
  var yes=mapper.readValue("{\"nickname\":\"Name\",\"useGooglePhoto\":true}",GoogleInputs.Signup.class);
  assertThat(omitted.useGooglePhoto()).isFalse();assertThat(no.useGooglePhoto()).isFalse();assertThat(yes.useGooglePhoto()).isTrue();
 }
 @Test void currentPasswordRequestValidationCountsUnicodeCodePoints(){
  try(var factory=Validation.buildDefaultValidatorFactory()){
   var validator=factory.getValidator();String password="😀".repeat(128);
   assertThat(validator.validate(new GoogleInputs.Start("link",false,password))).isEmpty();assertThat(validator.validate(new GoogleInputs.Password(password))).isEmpty();
   assertThat(validator.validate(new GoogleInputs.Start("link",false,password+"😀"))).isNotEmpty();assertThat(validator.validate(new GoogleInputs.Password(password+"😀"))).isNotEmpty();
  }
 }

 @Test void loginHintIsNormalizedValidatedAndLimitedToLogin(){
  try(var factory=Validation.buildDefaultValidatorFactory()){
   var validator=factory.getValidator();
   var input=new GoogleInputs.Start("login",true,null," A@Example.com ");
   assertThat(input.loginHint()).isEqualTo("a@example.com");assertThat(validator.validate(input)).isEmpty();
   for(String invalid:new String[]{"", "bad", "a@b\r\nInjected", "x".repeat(255)+"@example.com"})assertThat(validator.validate(new GoogleInputs.Start("login",true,null,invalid))).isNotEmpty();
   assertThat(validator.validate(new GoogleInputs.Start("link",false,null,"a@example.com"))).isNotEmpty();
   assertThat(input.toString()).doesNotContain("example.com");
  }
 }

}
