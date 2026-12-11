package com.danielhw99.auth.google;
import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.banner.config.BannerProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Component;
@Component @ConditionalOnProperty(name="moneysheet.google.enabled",havingValue="true")
public class GoogleSecurityConfigurer {
 private final ClientRegistrationRepository clients;private final GoogleFlowStore flows;private final GoogleProperties properties;
 private final GoogleAccountService accounts;private final AuthController authentication;private final HttpSessionSecurityContextRepository contexts;private final BannerProperties banners;private final GoogleProfileImageService images;
 public GoogleSecurityConfigurer(ClientRegistrationRepository clients,GoogleFlowStore flows,GoogleProperties properties,GoogleAccountService accounts,AuthController authentication,HttpSessionSecurityContextRepository contexts,BannerProperties banners,GoogleProfileImageService images){this.images=images;this.clients=clients;this.flows=flows;this.properties=properties;this.accounts=accounts;this.authentication=authentication;this.contexts=contexts;this.banners=banners;}
 public void configure(HttpSecurity http)throws Exception {
  var delegate=new DefaultOAuth2AuthorizationRequestResolver(clients,"/api/v1/auth/google/authorization");
  delegate.setAuthorizationRequestCustomizer(builder->{OAuth2AuthorizationRequestCustomizers.withPkce().accept(builder);builder.additionalParameters(parameters->parameters.put("prompt","select_account"));});
  OAuth2AuthorizationRequestResolver resolver=new OAuth2AuthorizationRequestResolver(){
   private void check(HttpServletRequest request){if(banners.getAdminPort()!=0&&banners.getAdminPort()==request.getLocalPort())throw new OAuth2AuthenticationException("access_denied");try{flows.flow(request.getSession(false),false);}catch(RuntimeException invalid){throw new OAuth2AuthenticationException("invalid_request");}}
   @Override public OAuth2AuthorizationRequest resolve(HttpServletRequest request){if(!request.getRequestURI().startsWith("/api/v1/auth/google/authorization/"))return null;check(request);return delegate.resolve(request);}
   @Override public OAuth2AuthorizationRequest resolve(HttpServletRequest request,String id){check(request);return delegate.resolve(request,id);}
  };
  http.oauth2Login(oauth->oauth.clientRegistrationRepository(clients)
   .authorizationEndpoint(endpoint->endpoint.authorizationRequestResolver(resolver))
   .redirectionEndpoint(endpoint->endpoint.baseUri("/api/v1/auth/google/callback"))
   .authorizedClientRepository(new OAuth2AuthorizedClientRepository(){
    @Override public <T extends OAuth2AuthorizedClient>T loadAuthorizedClient(String id,Authentication principal,HttpServletRequest request){return null;}
    @Override public void saveAuthorizedClient(OAuth2AuthorizedClient client,Authentication principal,HttpServletRequest request,HttpServletResponse response){/* Authentication only: no token persistence. */}
    @Override public void removeAuthorizedClient(String id,Authentication principal,HttpServletRequest request,HttpServletResponse response){ }
   })
   .successHandler((request,response,auth)->{
    try{
     var flow=flows.flow(request.getSession(false),true);var identity=GoogleIdentity.verified((OidcUser)auth.getPrincipal());clearAuthentication(request,response);
     if("login".equals(flow.purpose())){
      var principal=accounts.signIn(identity);
      if(principal==null){
       boolean existingEmail=accounts.emailExists(identity.email());
       if(!existingEmail){Object picture=((OidcUser)auth.getPrincipal()).getClaims().get("picture");identity=identity.withPhoto(images.load(picture instanceof String value?value:null));}
       flows.result(request.getSession(),existingEmail?"link_required":"signup_required",identity,null,0,flow.rememberMe());
      }
      else{authentication.establishGoogle(principal,flow.rememberMe(),request,response);flows.clear(request.getSession());}
     }else if("link".equals(flow.purpose())){
      var principal=accounts.link(flow.owner(),flow.version(),identity);authentication.establishGoogle(principal,false,request,response);flows.clear(request.getSession());
     }else{
      var principal=accounts.reauthenticate(flow.owner(),flow.version(),identity);authentication.establishGoogle(principal,false,request,response);
      flows.result(request.getSession(),"reauthenticated",identity,principal.userId(),principal.sessionVersion(),false);
     }
     response.sendRedirect(properties.redirectUri().resolve("/?google="+("login".equals(flow.purpose())?"login":"account")).toASCIIString());
    }catch(RuntimeException invalid){fail(request,response);}
   }).failureHandler((request,response,error)->fail(request,response)));
 }
 private void clearAuthentication(HttpServletRequest request,HttpServletResponse response){var context=SecurityContextHolder.createEmptyContext();SecurityContextHolder.setContext(context);contexts.saveContext(context,request,response);}
 private void fail(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{clearAuthentication(request,response);flows.clear(request.getSession(false));flows.result(request.getSession(),"error",null,null,0,false);response.sendRedirect(properties.redirectUri().resolve("/?google=login").toASCIIString());}
}
