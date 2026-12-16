package com.danielhw99.auth.google;

import java.time.Duration;
import java.util.List;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Component
@ConditionalOnProperty(name="moneysheet.google.enabled",havingValue="true")
public class GoogleCredentialVerifier {
 private final JwtDecoder decoder;
 public record Verified(GoogleIdentity identity,String picture) {
  @Override public String toString(){return "Verified[REDACTED]";}
 }
 @Autowired public GoogleCredentialVerifier(ClientRegistrationRepository clients){
  var registration=clients.findByRegistrationId("google");
  var factory=new SimpleClientHttpRequestFactory();factory.setConnectTimeout(Duration.ofSeconds(3));factory.setReadTimeout(Duration.ofSeconds(3));
  var configured=NimbusJwtDecoder.withJwkSetUri(registration.getProviderDetails().getJwkSetUri()).jwsAlgorithm(SignatureAlgorithm.RS256).restOperations(new RestTemplate(factory)).build();
  configured.setJwtValidator(new OidcIdTokenValidator(registration));decoder=configured;
 }
 GoogleCredentialVerifier(JwtDecoder decoder){this.decoder=decoder;}
 public Verified verify(String credential,String nonce){
  try{
   var jwt=decoder.decode(credential);
   if(nonce==null||!nonce.equals(jwt.getClaimAsString("nonce")))throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
   var token=new OidcIdToken(jwt.getTokenValue(),jwt.getIssuedAt(),jwt.getExpiresAt(),jwt.getClaims());
   var user=new DefaultOidcUser(List.of(new OidcUserAuthority(token)),token);
   var identity=GoogleIdentity.verified(user);
   Object picture=jwt.getClaims().get("picture");
   return new Verified(identity,picture instanceof String value?value:null);
  }catch(RuntimeException invalid){throw new ApiException(ErrorCode.INVALID_CREDENTIALS);}
 }
}
