package com.danielhw99.auth.google;
import java.io.Serializable;
import java.util.Locale;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
// Construct only from the OIDC provider after Spring validates signature/iss/aud/nonce.
public record GoogleIdentity(String subject,String email,boolean authoritativeEmail,String name,byte[] photo) implements Serializable {
 public GoogleIdentity(String subject,String email,boolean authoritativeEmail){this(subject,email,authoritativeEmail,null,null);}
 public GoogleIdentity {
  if(subject==null || subject.isBlank() || subject.length()>255 || !subject.matches("[\\x21-\\x7e]+")
    ||email==null||email.length()>254||!email.matches("[^\\s@]+@[^\\s@.]+(?:\\.[^\\s@.]+)+"))throw new ApiException(ErrorCode.VALIDATION);
  email=email.strip().toLowerCase(Locale.ROOT);
  if(name!=null){name=name.replaceAll("\\p{Cntrl}","").strip();if(name.length()>50){name=name.substring(0,50);if(Character.isHighSurrogate(name.charAt(49)))name=name.substring(0,49);}if(name.isEmpty())name=null;}
  if(photo!=null){if(photo.length>524288)throw new ApiException(ErrorCode.VALIDATION);photo=photo.clone();}
 }
 public static GoogleIdentity verified(OidcUser user) {
  if(!Boolean.TRUE.equals(user.getEmailVerified()))throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
  String email=user.getEmail();String domain=user.getClaimAsString("hd");
  return new GoogleIdentity(user.getSubject(),email,email!=null&&email.toLowerCase(Locale.ROOT).endsWith("@gmail.com")||(domain!=null&&!domain.isBlank()),user.getClaims().get("name") instanceof String value?value:null,null);
 }
 public boolean hasPhoto(){return photo!=null&&photo.length>0;}
 @Override public byte[] photo(){return photo==null?null:photo.clone();}
 public GoogleIdentity withPhoto(byte[] bytes){return new GoogleIdentity(subject,email,authoritativeEmail,name,bytes);}
 @Override public String toString(){return "GoogleIdentity[REDACTED]";}
}
