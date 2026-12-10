package com.danielhw99.auth.google;
import java.io.Serializable;
import java.util.Locale;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
// Construct only from the OIDC provider after Spring validates signature/iss/aud/nonce.
public record GoogleIdentity(String subject,String email,boolean authoritativeEmail) implements Serializable {
 public GoogleIdentity {
  if(subject==null || subject.isBlank() || subject.length()>255 || !subject.matches("[\\x21-\\x7e]+")
    ||email==null||email.length()>254||!email.matches("[^\\s@]+@[^\\s@.]+(?:\\.[^\\s@.]+)+"))throw new ApiException(ErrorCode.VALIDATION);
  email=email.strip().toLowerCase(Locale.ROOT);
 }
 public static GoogleIdentity verified(OidcUser user) {
  if(!Boolean.TRUE.equals(user.getEmailVerified()))throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
  String email=user.getEmail();String domain=user.getClaimAsString("hd");
  return new GoogleIdentity(user.getSubject(),email,email!=null&&email.toLowerCase(Locale.ROOT).endsWith("@gmail.com")||(domain!=null&&!domain.isBlank()));
 }
 @Override public String toString(){return "GoogleIdentity[REDACTED]";}
}
