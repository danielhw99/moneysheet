package com.danielhw99.user.email;
import com.danielhw99.auth.dto.LoginInput;
import java.util.Locale;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.CodePointLength;
public final class EmailChangeInputs {
 private EmailChangeInputs() { }
 private static String normalize(String email){return email==null?null:email.strip().toLowerCase(Locale.ROOT);}
 @io.swagger.v3.oas.annotations.media.Schema(name="EmailChangeRequest")
 public record Request(@NotBlank @Email @Pattern(regexp=LoginInput.EMAIL_PATTERN) @Size(max=254) String newEmail,@CodePointLength(max=128) String currentPassword){public Request {newEmail=normalize(newEmail);}@Override public String toString(){return "EmailChangeRequest[REDACTED]";}}
 @io.swagger.v3.oas.annotations.media.Schema(name="EmailChangeConfirmation")
 public record Confirmation(@NotBlank @Pattern(regexp="[0-9a-fA-F-]{36}") String challengeId,@NotBlank @Pattern(regexp="[0-9]{6}") String code){@Override public String toString(){return "EmailChangeConfirmation[REDACTED]";}}
 @io.swagger.v3.oas.annotations.media.Schema(name="EmailChangeInput")
 public record Change(@NotBlank @Email @Pattern(regexp=LoginInput.EMAIL_PATTERN) @Size(max=254) String newEmail,@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String verificationToken){public Change {newEmail=normalize(newEmail);}@Override public String toString(){return "EmailChange[REDACTED]";}}
}
