package com.danielhw99.auth.reset;

import com.danielhw99.auth.dto.LoginInput;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import org.hibernate.validator.constraints.CodePointLength;

public final class PasswordResetInputs {
 private PasswordResetInputs() { }
 public static String normalize(String email){return email==null?null:email.strip().toLowerCase(Locale.ROOT);}
 public record Request(@NotBlank @Email @Pattern(regexp=LoginInput.EMAIL_PATTERN) @Size(max=254) String email) {
  public Request {email=normalize(email);}
  @Override public String toString(){return "PasswordResetRequest[REDACTED]";}
 }
 public record Confirmation(
  @NotBlank @Email @Pattern(regexp=LoginInput.EMAIL_PATTERN) @Size(max=254) String email,
  @NotBlank @Pattern(regexp="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}") String challengeId,
  @NotBlank @Pattern(regexp="[0-9]{6}") String code) {
  public Confirmation {email=normalize(email);}
  @Override public String toString(){return "PasswordResetConfirmation[REDACTED]";}
 }
 public record Reset(
  @NotBlank @Email @Pattern(regexp=LoginInput.EMAIL_PATTERN) @Size(max=254) String email,
  @NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String verificationToken,
  @NotBlank @CodePointLength(min=10,max=20) String newPassword) {
  public Reset {email=normalize(email);}
  @Override public String toString(){return "PasswordReset[REDACTED]";}
 }
}
