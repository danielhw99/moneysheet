package com.danielhw99.auth.google;
import java.net.URI;
import java.time.Instant;
import java.util.Date;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
class GoogleCredentialVerifierTest {
 RSAKey key;GoogleCredentialVerifier verifier;
 @BeforeEach void setup()throws Exception{
  key=new RSAKeyGenerator(2048).generate();var decoder=NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).build();
  var registration=new GoogleSecurityConfiguration().googleClients(new GoogleProperties(true,"client-id","secret",URI.create("http://localhost/api/v1/auth/google/callback"))).findByRegistrationId("google");decoder.setJwtValidator(new OidcIdTokenValidator(registration));verifier=new GoogleCredentialVerifier(decoder);
 }
 String token(String issuer,String audience,String nonce,boolean verified,Instant expires,RSAKey signing)throws Exception{
  var claims=new JWTClaimsSet.Builder().issuer(issuer).audience(audience).subject("subject").issueTime(Date.from(Instant.now().minusSeconds(10))).expirationTime(Date.from(expires)).claim("nonce",nonce).claim("email","person@gmail.com").claim("email_verified",verified).claim("name","Google Name").build();var jwt=new SignedJWT(new JWSHeader(JWSAlgorithm.RS256),claims);jwt.sign(new RSASSASigner(signing));return jwt.serialize();
 }
 @Test void validSignatureAudienceIssuerExpiryNonceAndVerifiedEmailProduceIdentity()throws Exception{
  var value=verifier.verify(token("https://accounts.google.com","client-id","nonce",true,Instant.now().plusSeconds(300),key),"nonce");assertThat(value.identity().subject()).isEqualTo("subject");assertThat(value.identity().email()).isEqualTo("person@gmail.com");assertThat(value.identity().name()).isEqualTo("Google Name");
 }
 @Test void tamperedIssuerAudienceNonceExpiryAndSignatureAreRejected()throws Exception{
  for(String invalid:new String[]{token("https://evil.example","client-id","nonce",true,Instant.now().plusSeconds(300),key),token("https://accounts.google.com","other-client","nonce",true,Instant.now().plusSeconds(300),key),token("https://accounts.google.com","client-id","wrong",true,Instant.now().plusSeconds(300),key),token("https://accounts.google.com","client-id","nonce",false,Instant.now().plusSeconds(300),key),token("https://accounts.google.com","client-id","nonce",true,Instant.now().minusSeconds(300),key),token("https://accounts.google.com","client-id","nonce",true,Instant.now().plusSeconds(300),new RSAKeyGenerator(2048).generate())}){
   assertThatThrownBy(()->verifier.verify(invalid,"nonce")).isInstanceOfSatisfying(ApiException.class,error->assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
  }
 }
}
