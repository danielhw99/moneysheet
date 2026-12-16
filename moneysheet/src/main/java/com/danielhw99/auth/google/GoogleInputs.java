package com.danielhw99.auth.google;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.CodePointLength;
public final class GoogleInputs {
 private GoogleInputs() { }
 public record Start(@NotBlank @Pattern(regexp="login|link|reauth|email_change") String purpose,boolean rememberMe,@CodePointLength(max=128) String currentPassword,@jakarta.validation.constraints.Email @Size(max=254) String loginHint) {
  public Start(String purpose,boolean rememberMe,String currentPassword){this(purpose,rememberMe,currentPassword,null);}
  public Start { if(loginHint!=null)loginHint=loginHint.strip().toLowerCase(java.util.Locale.ROOT); }
  @AssertTrue public boolean isLoginHintValid(){return loginHint==null||(!loginHint.isBlank()&&"login".equals(purpose)&&loginHint.indexOf('@')>0);}
  @Override public String toString(){return "Start[REDACTED]";}
 }
 public record Signup(@NotBlank @Size(max=50) String nickname,@NotNull @AssertTrue Boolean termsAgreed,
  @NotBlank @Size(max=50) String termsVersion,@NotNull @AssertTrue Boolean privacyAgreed,
  @NotBlank @Size(max=50) String privacyPolicyVersion,@NotNull @AssertTrue Boolean ageConfirmed,
  @Size(max=43) String verificationToken,Boolean useGooglePhoto,@NotBlank @Size(max=64) String resultId) {
  public Signup(String nickname,Boolean termsAgreed,String termsVersion,Boolean privacyAgreed,String privacyPolicyVersion,Boolean ageConfirmed,String verificationToken,Boolean useGooglePhoto){this(nickname,termsAgreed,termsVersion,privacyAgreed,privacyPolicyVersion,ageConfirmed,verificationToken,useGooglePhoto,null);}
  public Signup { useGooglePhoto=Boolean.TRUE.equals(useGooglePhoto); }
  public Signup(String nickname,Boolean termsAgreed,String termsVersion,Boolean privacyAgreed,String privacyPolicyVersion,Boolean ageConfirmed,String verificationToken){this(nickname,termsAgreed,termsVersion,privacyAgreed,privacyPolicyVersion,ageConfirmed,verificationToken,false,null);}
  @Override public String toString(){return "Signup[REDACTED]";} }
 public record Password(@NotBlank @CodePointLength(max=128) String currentPassword) { @Override public String toString(){return "Password[REDACTED]";} }
}
