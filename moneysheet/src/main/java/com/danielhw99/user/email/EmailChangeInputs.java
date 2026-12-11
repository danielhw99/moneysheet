package com.danielhw99.user.email;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.CodePointLength;
public final class EmailChangeInputs {
 private EmailChangeInputs() { }
 public record Request(@NotBlank @Email @Size(max=254) String newEmail,@CodePointLength(max=128) String currentPassword){@Override public String toString(){return "EmailChangeRequest[REDACTED]";}}
 public record Confirmation(@NotBlank @Pattern(regexp="[0-9a-fA-F-]{36}") String challengeId,@NotBlank @Pattern(regexp="[0-9]{6}") String code){@Override public String toString(){return "EmailChangeConfirmation[REDACTED]";}}
 public record Change(@NotBlank @Email @Size(max=254) String newEmail,@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String verificationToken){@Override public String toString(){return "EmailChange[REDACTED]";}}
}
