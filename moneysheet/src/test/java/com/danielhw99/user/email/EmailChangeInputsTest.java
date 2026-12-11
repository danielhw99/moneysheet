package com.danielhw99.user.email;

import static org.assertj.core.api.Assertions.assertThat;
import com.danielhw99.auth.dto.LoginInput;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class EmailChangeInputsTest {
 static final ValidatorFactory FACTORY=Validation.buildDefaultValidatorFactory();
 static final Validator VALIDATOR=FACTORY.getValidator();
 @AfterAll static void closeValidator(){FACTORY.close();}
 @Test void requestAndChangeNormalizeBeforeBeanValidation(){
  var request=new EmailChangeInputs.Request("  New@Example.COM  ","current");
  var change=new EmailChangeInputs.Change("  New@Example.COM  ","a".repeat(43));
  assertThat(request.newEmail()).isEqualTo("new@example.com");assertThat(change.newEmail()).isEqualTo(request.newEmail());
  assertThat(VALIDATOR.validate(request)).isEmpty();assertThat(VALIDATOR.validate(change)).isEmpty();
 }
 @Test void addressAcceptanceMatchesLogin(){
  for(String email:new String[]{null,"", " ","local@localhost","name@example.com", "  NAME@EXAMPLE.COM  ","name+tag@sub.example.co.kr","bad space@example.com","name@b..com","name@.com","a".repeat(255)+"@example.com"}){
   boolean login=VALIDATOR.validateProperty(new LoginInput(email,"current"),"email").isEmpty();
   assertThat(VALIDATOR.validate(new EmailChangeInputs.Request(email,"current")).isEmpty()).as("request %s",email).isEqualTo(login);
   assertThat(VALIDATOR.validate(new EmailChangeInputs.Change(email,"a".repeat(43))).isEmpty()).as("change %s",email).isEqualTo(login);
  }
 }
}
