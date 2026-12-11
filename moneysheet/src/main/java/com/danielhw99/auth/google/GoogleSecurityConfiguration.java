package com.danielhw99.auth.google;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
@Configuration(proxyBeanMethods=false) @EnableConfigurationProperties(GoogleProperties.class)
public class GoogleSecurityConfiguration {
 @Bean @ConditionalOnProperty(name="moneysheet.google.enabled",havingValue="true")
 public ClientRegistrationRepository googleClients(GoogleProperties properties){
  // Explicit provider endpoints avoid outbound discovery while the app starts.
  return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("google")
   .clientId(properties.clientId()).clientSecret(properties.clientSecret()).clientName("Google")
   .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC).authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
   .redirectUri(properties.redirectUri().toASCIIString()).scope("openid","email","profile")
   .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth").tokenUri("https://oauth2.googleapis.com/token")
   .jwkSetUri("https://www.googleapis.com/oauth2/v3/certs").issuerUri("https://accounts.google.com")
   .userInfoUri("https://openidconnect.googleapis.com/v1/userinfo").userNameAttributeName("sub").build());
 }
}
