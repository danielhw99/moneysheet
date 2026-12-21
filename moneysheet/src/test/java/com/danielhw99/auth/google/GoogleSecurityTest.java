package com.danielhw99.auth.google;
import java.net.URI;
import java.time.Clock;
import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.auth.security.SecurityConfiguration;
import com.danielhw99.auth.security.SecurityErrorWriter;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.user.repository.UserRepository;
import com.danielhw99.user.service.AccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
@SpringJUnitConfig(GoogleSecurityTest.Config.class) @WebAppConfiguration
@TestPropertySource(properties={"moneysheet.google.enabled=true","moneysheet.google.client-id=test-client","moneysheet.google.client-secret=test-secret","moneysheet.google.redirect-uri=http://127.0.0.1:8460/api/v1/auth/google/callback"})
class GoogleSecurityTest {
 @Configuration @EnableWebMvc @Import({SecurityConfiguration.class,SecurityErrorWriter.class,GoogleSecurityConfiguration.class,GoogleSecurityConfigurer.class,GoogleController.class,GoogleFlowStore.class,GoogleCredentialAttempts.class,GoogleCredentialController.class,com.danielhw99.user.email.EmailChangeController.class})
 static class Config {
  @Bean GoogleCredentialVerifier credentialVerifier(){return mock(GoogleCredentialVerifier.class);}
 @Bean JsonMapper mapper(){return JsonMapper.builder().build();}
  @Bean AuthRateLimiter limiter(Clock clock){return new AuthRateLimiter(clock);}
  @Bean UserRepository users(){return mock(UserRepository.class);}
  @Bean RememberLoginService remember(){return mock(RememberLoginService.class);}
  @Bean GoogleProfileImageService images(){return mock(GoogleProfileImageService.class);}
  @Bean GoogleAccountService accounts(){return mock(GoogleAccountService.class);}
  @Bean AccountService accountService(){return mock(AccountService.class);}
  @Bean com.danielhw99.user.email.EmailChangeService emailChanges(){return mock(com.danielhw99.user.email.EmailChangeService.class);}
  @Bean AuthController auth(){return mock(AuthController.class);}
  @Bean BannerProperties banners(){return new BannerProperties();}
 }
 @Autowired WebApplicationContext context;
 @Autowired GoogleFlowStore flows;
 MockMvc mvc;
 @BeforeEach void setup(){mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();}
 @Test void startRequiresCsrfAndAuthorizationHasStateNonceAndPkce()throws Exception {
  mvc.perform(post("/api/v1/auth/google/start").contentType("application/json").content("{\"purpose\":\"login\",\"rememberMe\":true}")).andExpect(status().isForbidden());
  var started=mvc.perform(post("/api/v1/auth/google/start").with(csrf()).contentType("application/json").content("{\"purpose\":\"login\",\"rememberMe\":true}")).andExpect(status().isOk()).andReturn();
  var session=(MockHttpSession)started.getRequest().getSession();
  var response=mvc.perform(get("/api/v1/auth/google/authorization/google").session(session)).andExpect(status().is3xxRedirection()).andReturn().getResponse();
  String location=response.getHeader("Location");assertThat(location).startsWith("https://accounts.google.com/o/oauth2/v2/auth?");
  assertThat(location).contains("state=","nonce=","code_challenge=","code_challenge_method=S256");
  assertThat(java.net.URLDecoder.decode(location,java.nio.charset.StandardCharsets.UTF_8)).contains("profile");
  assertThat(location).doesNotContain("test-secret","access_token","refresh_token");assertThat(flows.flow(session,false).rememberMe()).isTrue();
 }
 @Test void startWithoutRememberMeReproducesMalformedRequest()throws Exception {
  mvc.perform(post("/api/v1/auth/google/start").with(csrf()).contentType("application/json").content("{\"purpose\":\"link\",\"currentPassword\":\"synthetic-password\"}")).andExpect(status().isBadRequest());
  mvc.perform(post("/api/v1/auth/google/start").with(csrf()).contentType("application/json").content("{\"purpose\":\"login\",\"rememberMe\":false}")).andExpect(status().isOk());
 }
 @Test void unknownStateFailsWithoutCreatingAnAuthenticatedSession()throws Exception {
  var result=mvc.perform(get("/api/v1/auth/google/callback").param("code","untrusted").param("state","unknown")).andExpect(status().is3xxRedirection()).andReturn();
  assertThat(result.getResponse().getHeader("Location")).isEqualTo("http://127.0.0.1:8460/?google=login");
  assertThat(result.getRequest().getSession().getAttribute("SPRING_SECURITY_CONTEXT")).isNull();
  assertThat(flows.result(result.getRequest().getSession(false),false)).isNull();
 }
 @Test void unauthenticatedAccountMutationStaysProtected()throws Exception {
  mvc.perform(post("/api/v1/me/google-deletion").with(csrf())).andExpect(status().isUnauthorized());
  mvc.perform(get("/api/v1/me/authentication-methods")).andExpect(status().isUnauthorized());
 }
 @Test void profilePreviewOnlyComesFromThePendingSignupSession()throws Exception {
  var session=new MockHttpSession();var identity=new GoogleIdentity("subject","person@gmail.com",true,"Google Name",new byte[]{1,2,3});
  putResult(flows,session,"signup_required",identity,null,0,false);
  var response=mvc.perform(get("/api/v1/auth/google/status").session(session)).andExpect(status().isOk()).andReturn().getResponse();
  assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
  assertThat(response.getContentAsString()).contains("Google Name","data:image/jpeg;base64,AQID").doesNotContain("googleusercontent.com");
  var other=mvc.perform(get("/api/v1/auth/google/status").session(new MockHttpSession())).andReturn().getResponse().getContentAsString();
  assertThat(other).doesNotContain("Google Name","data:image/jpeg");
  putResult(flows,session,"reauthenticated",identity,7L,0,false);
  var proof=mvc.perform(get("/api/v1/auth/google/status").session(session)).andReturn().getResponse().getContentAsString();
  assertThat(proof).doesNotContain("Google Name","data:image/jpeg");
 }
 @Test void disabledFeatureDoesNotExposePendingProfileHints(){
  var controller=new GoogleController(new GoogleProperties(false,null,null,null),mock(GoogleAccountService.class),flows,mock(AuthController.class),mock(AccountService.class),new BannerProperties());
  var request=new org.springframework.mock.web.MockHttpServletRequest();var session=new MockHttpSession();request.setSession(session);
  putResult(flows,session,"signup_required",new GoogleIdentity("subject","person@gmail.com",true,"Name",new byte[]{1}),null,0,false);
  var result=controller.status(request,new org.springframework.mock.web.MockHttpServletResponse());
  assertThat(result.name()).isNull();assertThat(result.hasPhoto()).isFalse();assertThat(result.photoDataUrl()).isNull();
 }

 private static void putResult(GoogleFlowStore store,MockHttpSession session,String status,GoogleIdentity identity,Long owner,long version,boolean remember){
  store.begin(session,"login",owner,version,remember);store.result(session,store.flow(session,true),status,identity,owner,version,remember);
 }

 private MockHttpSession applicationSession(){
  var user=new com.danielhw99.user.entity.User("existing@gmail.com","existing@gmail.com","Existing","hash","2026-12-01",java.time.LocalDateTime.now());org.springframework.test.util.ReflectionTestUtils.setField(user,"id",7L);user.verifyEmail();
  org.mockito.Mockito.when(context.getBean(UserRepository.class).findById(7L)).thenReturn(java.util.Optional.of(user));
  var session=new MockHttpSession();var saved=org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();saved.setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(com.danielhw99.auth.security.AuthPrincipal.from(user),null,java.util.List.of()));session.setAttribute("SPRING_SECURITY_CONTEXT",saved);
  session.setAttribute(com.danielhw99.auth.security.SessionExpiryFilter.LOGIN_AT,java.time.Instant.now());session.setAttribute(com.danielhw99.auth.security.SessionExpiryFilter.LAST_SEEN,java.time.Instant.now());return session;
 }
 @Test void unrelatedCallbackPreservesApplicationAuthenticationAndTheNewFlow()throws Exception{
  var session=applicationSession();Object saved=session.getAttribute("SPRING_SECURITY_CONTEXT");flows.begin(session,"link",7L,0,false);var flow=flows.flow(session,false);
  mvc.perform(get("/api/v1/auth/google/callback").session(session).param("code","unrelated").param("state","wrong")).andExpect(status().is3xxRedirection());
  assertThat(session.getAttribute("SPRING_SECURITY_CONTEXT")).isSameAs(saved);assertThat(flows.flow(session,false)).isEqualTo(flow);assertThat(flows.result(session,false)).isNull();
 }
 @Test void failureForTheIssuedStateRetainsTheExistingFailureBehavior()throws Exception{
  var session=applicationSession();flows.begin(session,"link",7L,0,false);
  String location=mvc.perform(get("/api/v1/auth/google/authorization/google").session(session)).andReturn().getResponse().getHeader("Location");
  String state=java.util.Arrays.stream(URI.create(location).getRawQuery().split("&")).filter(part->part.startsWith("state=")).map(part->java.net.URLDecoder.decode(part.substring(6),java.nio.charset.StandardCharsets.UTF_8)).findFirst().orElseThrow();
  mvc.perform(get("/api/v1/auth/google/callback").session(session).param("error","access_denied").param("state",state)).andExpect(status().is3xxRedirection());
  var saved=(org.springframework.security.core.context.SecurityContext)session.getAttribute("SPRING_SECURITY_CONTEXT");assertThat(saved==null?null:saved.getAuthentication()).isNull();assertThat(flows.result(session,false).status()).isEqualTo("error");
 }

 @Test void emailChangeEndpointsRequireSessionAndCsrf()throws Exception{
  for(String path:new String[]{"/api/v1/me/email-change/challenges","/api/v1/me/email-change/confirmations"}){
   mvc.perform(post(path).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
   mvc.perform(post(path).session(applicationSession()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  }
  mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/me/email").with(csrf()).contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
  mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/me/email").session(applicationSession()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
 }
 @Test void emailChangeReauthenticationFailureKeepsApplicationSession()throws Exception{
  var session=applicationSession();var saved=session.getAttribute("SPRING_SECURITY_CONTEXT");
  mvc.perform(post("/api/v1/auth/google/start").session(session).with(csrf()).contentType("application/json").content("{\"purpose\":\"email_change\",\"rememberMe\":false}")).andExpect(status().isOk());
  String location=mvc.perform(get("/api/v1/auth/google/authorization/google").session(session)).andReturn().getResponse().getHeader("Location");
  String state=java.util.Arrays.stream(URI.create(location).getRawQuery().split("&")).filter(part->part.startsWith("state=")).map(part->java.net.URLDecoder.decode(part.substring(6),java.nio.charset.StandardCharsets.UTF_8)).findFirst().orElseThrow();
  mvc.perform(get("/api/v1/auth/google/callback").session(session).param("error","access_denied").param("state",state)).andExpect(status().is3xxRedirection());
  assertThat(session.getAttribute("SPRING_SECURITY_CONTEXT")).isSameAs(saved);assertThat(flows.result(session,false).status()).isEqualTo("error");
 }
 @Test void emailChangeSuccessProducesSeparateProofWithoutReplacingLogin()throws Exception{
  var session=applicationSession();Object saved=session.getAttribute("SPRING_SECURITY_CONTEXT");flows.begin(session,"email_change",7L,0,false);var flow=flows.flow(session,false);
  var request=new org.springframework.mock.web.MockHttpServletRequest(context.getServletContext());request.setSession(session);request.setAttribute(GoogleFlowStore.CALLBACK_FLOW,flow);
  var response=new org.springframework.mock.web.MockHttpServletResponse();
  var oidc=new org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser(java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")),new org.springframework.security.oauth2.core.oidc.OidcIdToken("synthetic",java.time.Instant.now(),java.time.Instant.now().plusSeconds(300),java.util.Map.of("sub","subject","email","person@gmail.com","email_verified",true)));
  var auth=org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(oidc,null,oidc.getAuthorities());
  org.mockito.Mockito.when(context.getBean(GoogleAccountService.class).reauthenticate(org.mockito.ArgumentMatchers.eq(7L),org.mockito.ArgumentMatchers.eq(0L),org.mockito.ArgumentMatchers.any())).thenReturn(new com.danielhw99.auth.security.AuthPrincipal(7L,"existing@gmail.com","Existing",0));
  var chain=context.getBean(org.springframework.security.web.FilterChainProxy.class);
  var filter=chain.getFilterChains().stream().flatMap(c->c.getFilters().stream()).filter(f->f instanceof org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter).findFirst().orElseThrow();
  var handler=(org.springframework.security.web.authentication.AuthenticationSuccessHandler)org.springframework.test.util.ReflectionTestUtils.getField(filter,"successHandler");
  try{handler.onAuthenticationSuccess(request,response,auth);assertThat(session.getAttribute("SPRING_SECURITY_CONTEXT")).isSameAs(saved);assertThat(flows.result(session,false).status()).isEqualTo("email_change_verified");assertThat(flows.result(session,false).owner()).isEqualTo(7L);}
  finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
 }
 @Test void emailChangeFilterSuccessRetainsApplicationPrincipalForFollowingRequests()throws Exception{
  var session=applicationSession();Object saved=session.getAttribute("SPRING_SECURITY_CONTEXT");flows.begin(session,"email_change",7L,0,false);var flow=flows.flow(session,false);
  var request=new org.springframework.mock.web.MockHttpServletRequest(context.getServletContext());request.setSession(session);request.setAttribute(GoogleFlowStore.CALLBACK_FLOW,flow);
  var response=new org.springframework.mock.web.MockHttpServletResponse();
  var oidc=new org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser(java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")),new org.springframework.security.oauth2.core.oidc.OidcIdToken("synthetic",java.time.Instant.now(),java.time.Instant.now().plusSeconds(300),java.util.Map.of("sub","subject","email","person@gmail.com","email_verified",true)));
  var auth=org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(oidc,null,oidc.getAuthorities());
  org.mockito.Mockito.when(context.getBean(GoogleAccountService.class).reauthenticate(org.mockito.ArgumentMatchers.eq(7L),org.mockito.ArgumentMatchers.eq(0L),org.mockito.ArgumentMatchers.any())).thenReturn(new com.danielhw99.auth.security.AuthPrincipal(7L,"existing@gmail.com","Existing",0));
  var chain=context.getBean(org.springframework.security.web.FilterChainProxy.class);
  var filter=chain.getFilterChains().stream().flatMap(c->c.getFilters().stream()).filter(f->f instanceof org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter).findFirst().orElseThrow();
  var handler=(org.springframework.security.web.authentication.AuthenticationSuccessHandler)org.springframework.test.util.ReflectionTestUtils.getField(filter,"successHandler");
  try{org.springframework.test.util.ReflectionTestUtils.invokeMethod(filter,"successfulAuthentication",request,response,mock(jakarta.servlet.FilterChain.class),auth);assertThat(session.getAttribute("SPRING_SECURITY_CONTEXT")).isSameAs(saved);assertThat(flows.result(session,false).status()).isEqualTo("email_change_verified");assertThat(flows.result(session,false).owner()).isEqualTo(7L);assertThat(((org.springframework.security.core.context.SecurityContext)session.getAttribute("SPRING_SECURITY_CONTEXT")).getAuthentication().getPrincipal()).isInstanceOf(com.danielhw99.auth.security.AuthPrincipal.class);}
  finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
 }
 @Test void emailChangeFilterIdentityRejectionRetainsApplicationPrincipal()throws Exception{
  var session=applicationSession();Object saved=session.getAttribute("SPRING_SECURITY_CONTEXT");flows.begin(session,"email_change",7L,0,false);var flow=flows.flow(session,false);
  var request=new org.springframework.mock.web.MockHttpServletRequest(context.getServletContext());request.setSession(session);request.setAttribute(GoogleFlowStore.CALLBACK_FLOW,flow);
  var response=new org.springframework.mock.web.MockHttpServletResponse();
  var oidc=new org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser(java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")),new org.springframework.security.oauth2.core.oidc.OidcIdToken("synthetic",java.time.Instant.now(),java.time.Instant.now().plusSeconds(300),java.util.Map.of("sub","subject","email","person@gmail.com","email_verified",true)));
  var auth=org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(oidc,null,oidc.getAuthorities());
  org.mockito.Mockito.when(context.getBean(GoogleAccountService.class).reauthenticate(org.mockito.ArgumentMatchers.eq(7L),org.mockito.ArgumentMatchers.eq(0L),org.mockito.ArgumentMatchers.any())).thenThrow(new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.INVALID_CREDENTIALS));
  var chain=context.getBean(org.springframework.security.web.FilterChainProxy.class);
  var filter=chain.getFilterChains().stream().flatMap(c->c.getFilters().stream()).filter(f->f instanceof org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter).findFirst().orElseThrow();
  var handler=(org.springframework.security.web.authentication.AuthenticationSuccessHandler)org.springframework.test.util.ReflectionTestUtils.getField(filter,"successHandler");
  try{org.springframework.test.util.ReflectionTestUtils.invokeMethod(filter,"successfulAuthentication",request,response,mock(jakarta.servlet.FilterChain.class),auth);assertThat(session.getAttribute("SPRING_SECURITY_CONTEXT")).isSameAs(saved);assertThat(flows.result(session,false).status()).isEqualTo("error");assertThat(((org.springframework.security.core.context.SecurityContext)session.getAttribute("SPRING_SECURITY_CONTEXT")).getAuthentication().getPrincipal()).isInstanceOf(com.danielhw99.auth.security.AuthPrincipal.class);}
  finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
 }
 @Test void identityStartRequiresCsrfAndReturnsNoStoreChallenge()throws Exception{
  mvc.perform(post("/api/v1/auth/google/identity/start").contentType("application/json").content("{}" )).andExpect(status().isForbidden());
  var response=mvc.perform(post("/api/v1/auth/google/identity/start").with(csrf()).contentType("application/json").content("{\"rememberMe\":true}")).andExpect(status().isOk()).andReturn().getResponse();
  assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");assertThat(response.getContentAsString()).contains("nonce","attemptId","clientId").doesNotContain("test-secret");
  mvc.perform(post("/api/v1/auth/google/identity/credential").with(csrf()).contentType("application/json").content("{}" )).andExpect(status().isBadRequest());
 }

 @Test void oidcAuthorizationCannotAdoptTheCurrentGisAttempt()throws Exception{
  var session=new MockHttpSession();var attempts=new GoogleCredentialAttempts(flows);var challenge=attempts.begin(session,false);
  var result=mvc.perform(get("/api/v1/auth/google/authorization/google").session(session)).andReturn();
  assertThat(result.getResponse().getStatus()).isEqualTo(400);
  assertThat(result.getResponse().getHeader("Location")).isNull();
  assertThat(attempts.current(session,challenge.flow().id())).isSameAs(challenge);assertThat(flows.result(session,false)).isNull();
 }

 @Test void selectedLoginHintReachesGoogleWithStateAndPkceAndNewFlowClearsIt()throws Exception {
  var started=mvc.perform(post("/api/v1/auth/google/start").with(csrf()).contentType("application/json").content("{\"purpose\":\"login\",\"rememberMe\":false,\"loginHint\":\" A@Example.com \"}")).andExpect(status().isOk()).andReturn();
  var session=(MockHttpSession)started.getRequest().getSession();
  assertThat(started.getResponse().getContentAsString()).contains("?attempt="+flows.flow(session,false).id());
  String first=mvc.perform(get("/api/v1/auth/google/authorization/google").param("attempt",flows.flow(session,false).id()).session(session)).andExpect(status().is3xxRedirection()).andReturn().getResponse().getHeader("Location");
  assertThat(java.net.URLDecoder.decode(first,java.nio.charset.StandardCharsets.UTF_8)).contains("login_hint=a@example.com","state=","nonce=","code_challenge=").doesNotContain("prompt=select_account");
  mvc.perform(post("/api/v1/auth/google/start").session(session).with(csrf()).contentType("application/json").content("{\"purpose\":\"login\",\"rememberMe\":false}")).andExpect(status().isOk());
  String second=mvc.perform(get("/api/v1/auth/google/authorization/google").session(session)).andExpect(status().is3xxRedirection()).andReturn().getResponse().getHeader("Location");
  assertThat(second).contains("prompt=select_account").doesNotContain("login_hint");
 }


 @Test void staleStartCannotRedirectWithAnotherAttemptsEmail()throws Exception {
  var session=new MockHttpSession();
  flows.begin(session,"login",null,0,false,GoogleFlowStore.Protocol.OIDC,"a@example.com");
  String old=flows.flow(session,false).id();
  flows.begin(session,"login",null,0,false,GoogleFlowStore.Protocol.OIDC,"b@example.com");
  String current=flows.flow(session,false).id();
  mvc.perform(get("/api/v1/auth/google/authorization/google").session(session).param("attempt",old)).andExpect(status().isBadRequest());
  mvc.perform(get("/api/v1/auth/google/authorization/google").session(session)).andExpect(status().isBadRequest());
  mvc.perform(get("/api/v1/auth/google/authorization/google").session(session).param("attempt",current,old)).andExpect(status().isBadRequest());
  assertThat(flows.flow(session,false).id()).isEqualTo(current);
  var response=mvc.perform(get("/api/v1/auth/google/authorization/google").session(session).param("attempt",current)).andExpect(status().is3xxRedirection()).andReturn().getResponse();
  assertThat(java.net.URLDecoder.decode(response.getHeader("Location"),java.nio.charset.StandardCharsets.UTF_8)).contains("login_hint=b@example.com");
 }
}
