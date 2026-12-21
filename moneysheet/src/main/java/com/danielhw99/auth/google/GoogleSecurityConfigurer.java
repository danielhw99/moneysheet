package com.danielhw99.auth.google;
import com.danielhw99.auth.controller.AuthController;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;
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
 private static boolean matchesAttempt(HttpServletRequest request,GoogleFlowStore.Flow flow){
  String[] ids=request.getParameterValues("attempt");
  return ids==null?flow.loginHint()==null:ids.length==1&&flow.id().equals(ids[0]);
 }
 public void configure(HttpSecurity http)throws Exception {
  var delegate=new DefaultOAuth2AuthorizationRequestResolver(clients,"/api/v1/auth/google/authorization");
  delegate.setAuthorizationRequestCustomizer(builder->{OAuth2AuthorizationRequestCustomizers.withPkce().accept(builder);builder.additionalParameters(parameters->parameters.put("prompt","select_account"));});
  OAuth2AuthorizationRequestResolver resolver=new OAuth2AuthorizationRequestResolver(){
   private OAuth2AuthorizationRequest hinted(OAuth2AuthorizationRequest value,HttpServletRequest request){
    var flow=(GoogleFlowStore.Flow)request.getAttribute(GoogleFlowStore.CALLBACK_FLOW);
    if(value==null||flow.loginHint()==null)return value;
    return OAuth2AuthorizationRequest.from(value).additionalParameters(parameters->{parameters.remove("prompt");parameters.put("login_hint",flow.loginHint());}).build();
   }
   private void check(HttpServletRequest request){if(banners.getAdminPort()!=0&&banners.getAdminPort()==request.getLocalPort())throw new OAuth2AuthenticationException("access_denied");try{var flow=flows.flow(request.getSession(false),false);if(flow.protocol()!=GoogleFlowStore.Protocol.OIDC||!matchesAttempt(request,flow))throw new OAuth2AuthenticationException("invalid_request");request.setAttribute(GoogleFlowStore.CALLBACK_FLOW,flow);}catch(RuntimeException invalid){throw new OAuth2AuthenticationException("invalid_request");}}
   @Override public OAuth2AuthorizationRequest resolve(HttpServletRequest request){if(!request.getRequestURI().startsWith("/api/v1/auth/google/authorization/"))return null;check(request);return hinted(delegate.resolve(request),request);}
   @Override public OAuth2AuthorizationRequest resolve(HttpServletRequest request,String id){check(request);return hinted(delegate.resolve(request,id),request);}
  };
  http.addFilterBefore(new OncePerRequestFilter(){
   @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws java.io.IOException,ServletException{
    if(request.getRequestURI().startsWith(request.getContextPath()+"/api/v1/auth/google/authorization/")){
     try{var flow=flows.flow(request.getSession(false),false);if(flow.protocol()!=GoogleFlowStore.Protocol.OIDC||!matchesAttempt(request,flow)){response.sendError(400);return;}}catch(com.danielhw99.common.error.ApiException absent){response.sendError(400);return;}
    }
    if(request.getRequestURI().equals(request.getContextPath()+"/api/v1/auth/google/callback")&&flows.loadAuthorizationRequest(request)==null){redirect(request,response);return;}
    chain.doFilter(request,response);
   }
  },org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter.class);
  http.oauth2Login(oauth->{
   oauth.addObjectPostProcessor(new org.springframework.security.config.ObjectPostProcessor<org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter>(){
    @Override public <O extends org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter> O postProcess(O filter){
     filter.setSecurityContextRepository(new NullSecurityContextRepository());return filter;
    }
   });
   oauth.clientRegistrationRepository(clients).securityContextRepository(new NullSecurityContextRepository())
   .authorizationEndpoint(endpoint->endpoint.authorizationRequestResolver(resolver).authorizationRequestRepository(flows))
   .redirectionEndpoint(endpoint->endpoint.baseUri("/api/v1/auth/google/callback"))
   .authorizedClientRepository(new OAuth2AuthorizedClientRepository(){
    @Override public <T extends OAuth2AuthorizedClient>T loadAuthorizedClient(String id,Authentication principal,HttpServletRequest request){return null;}
    @Override public void saveAuthorizedClient(OAuth2AuthorizedClient client,Authentication principal,HttpServletRequest request,HttpServletResponse response){/* Authentication only: no token persistence. */}
    @Override public void removeAuthorizedClient(String id,Authentication principal,HttpServletRequest request,HttpServletResponse response){ }
   })
   .successHandler((request,response,auth)->{
    var session=request.getSession(false);var expected=(GoogleFlowStore.Flow)request.getAttribute(GoogleFlowStore.CALLBACK_FLOW);
    if(session==null){redirect(request,response);return;}
    synchronized(session){
    if(!flows.current(session,expected)||expected.protocol()!=GoogleFlowStore.Protocol.OIDC){restore(request);redirect(request,response);return;}
    try{
     var flow=flows.flow(session,true);var identity=GoogleIdentity.verified((OidcUser)auth.getPrincipal());
     if(!"email_change".equals(flow.purpose()))clearAuthentication(request,response);
     if("login".equals(flow.purpose())){
      var principal=accounts.signIn(identity);
      if(principal==null){
       boolean existingEmail=accounts.emailExists(identity.email());
       if(!existingEmail){Object picture=((OidcUser)auth.getPrincipal()).getClaims().get("picture");identity=identity.withPhoto(images.load(picture instanceof String value?value:null));}
       flows.result(request.getSession(),flow,existingEmail?"link_required":"signup_required",identity,null,0,flow.rememberMe());
      }
      else{authentication.establishGoogle(principal,flow.rememberMe(),request,response);flows.clear(request.getSession());}
     }else if("link".equals(flow.purpose())){
      var principal=accounts.link(flow.owner(),flow.version(),identity);authentication.establishGoogle(principal,false,request,response);flows.clear(request.getSession());
     }else if("email_change".equals(flow.purpose())){
      var principal=accounts.reauthenticate(flow.owner(),flow.version(),identity);restore(request);
      flows.result(request.getSession(),flow,"email_change_verified",identity,principal.userId(),principal.sessionVersion(),false);
     }else{
      var principal=accounts.reauthenticate(flow.owner(),flow.version(),identity);authentication.establishGoogle(principal,false,request,response);
      flows.result(request.getSession(),flow,"reauthenticated",identity,principal.userId(),principal.sessionVersion(),false);
     }
     response.sendRedirect(properties.redirectUri().resolve("/?google="+("login".equals(flow.purpose())?"login":"account")).toASCIIString());
    }catch(RuntimeException invalid){fail(request,response);}}
   }).failureHandler((request,response,error)->fail(request,response));});
 }
 private void clearAuthentication(HttpServletRequest request,HttpServletResponse response){var context=SecurityContextHolder.createEmptyContext();SecurityContextHolder.setContext(context);contexts.saveContext(context,request,response);}
 private void restore(HttpServletRequest request){SecurityContextHolder.setContext(contexts.loadDeferredContext(request).get());}
 private void redirect(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{response.sendRedirect(properties.redirectUri().resolve("/?google=login").toASCIIString());}
 private void fail(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{
  var session=request.getSession(false);var expected=(GoogleFlowStore.Flow)request.getAttribute(GoogleFlowStore.CALLBACK_FLOW);
  if(session==null){redirect(request,response);return;}
  synchronized(session){
   if(!flows.current(session,expected)||expected.protocol()!=GoogleFlowStore.Protocol.OIDC){restore(request);redirect(request,response);return;}
   if("email_change".equals(expected.purpose()))restore(request);else clearAuthentication(request,response);
   flows.result(session,expected,"error",null,null,0,false);
  }
  redirect(request,response);
 }
}
