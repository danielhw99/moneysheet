package com.danielhw99.auth.google;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
public final class GoogleInputs {
 private GoogleInputs() { }
 public record Start(@NotBlank @Pattern(regexp="login|link|reauth") String purpose,boolean rememberMe,@Size(max=128) String currentPassword) {
  @Override public String toString(){return "Start[REDACTED]";}
 }
 public record Signup(@NotBlank @Size(max=50) String nickname,@NotNull @AssertTrue Boolean termsAgreed,
  @NotBlank @Size(max=50) String termsVersion,@NotNull @AssertTrue Boolean privacyAgreed,
  @NotBlank @Size(max=50) String privacyPolicyVersion,@NotNull @AssertTrue Boolean ageConfirmed,
  @Size(max=43) String verificationToken,boolean useGooglePhoto) {
  public Signup(String nickname,Boolean termsAgreed,String termsVersion,Boolean privacyAgreed,String privacyPolicyVersion,Boolean ageConfirmed,String verificationToken){this(nickname,termsAgreed,termsVersion,privacyAgreed,privacyPolicyVersion,ageConfirmed,verificationToken,false);}
  @Override public String toString(){return "Signup[REDACTED]";} }
 public record Password(@NotBlank @Size(max=128) String currentPassword) { @Override public String toString(){return "Password[REDACTED]";} }
}
