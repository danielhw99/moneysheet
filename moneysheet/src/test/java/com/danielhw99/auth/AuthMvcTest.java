package com.danielhw99.auth;
import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.service.SignupService;
import com.danielhw99.auth.security.SecurityConfiguration;
import com.danielhw99.auth.security.SecurityErrorWriter;
import com.danielhw99.common.config.ApiJsonConfiguration;
import com.danielhw99.common.web.TraceIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.mockito.Mockito.*;
@WebMvcTest({AuthController.class,com.danielhw99.auth.controller.MeController.class})
@Import({SecurityConfiguration.class,com.danielhw99.auth.remember.RememberCookies.class,SecurityErrorWriter.class,ApiJsonConfiguration.class,TraceIdFilter.class})
class AuthMvcTest {
 @org.springframework.test.context.bean.override.mockito.MockitoBean com.danielhw99.auth.remember.RememberLoginService remember;

 @Autowired MockMvc mvc;
 @MockitoBean SignupService signup;
 @MockitoBean com.danielhw99.auth.security.AuthRateLimiter limiter;
 @MockitoBean com.danielhw99.user.repository.UserRepository users;
 @MockitoBean com.danielhw99.auth.service.LoginService login;
 @Test void suppliesCsrfAndCommonUnauthorizedResponse() throws Exception {
  mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty()).andExpect(jsonPath("$.headerName").value("X-CSRF-TOKEN"));
  mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED")).andExpect(jsonPath("$.fieldErrors").isArray()).andExpect(jsonPath("$.traceId").isNotEmpty());
 }
 @Test void rejectsMissingAndInvalidCsrf() throws Exception {
  mvc.perform(post("/api/v1/auth/signup").contentType("application/json").content("{}"))
   .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
  mvc.perform(post("/api/v1/auth/signup").with(csrf().useInvalidToken()).contentType("application/json").content("{}"))
   .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
  verifyNoInteractions(signup);
 }
 @Test void rejectsInvalidSignupAndUnknownProperty() throws Exception {
  mvc.perform(post("/api/v1/auth/signup").with(csrf()).contentType("application/json").content("{}"))
   .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
  mvc.perform(post("/api/v1/auth/signup").with(csrf()).contentType("application/json").content("{\"extra\":1}"))
   .andExpect(status().isBadRequest());
  verifyNoInteractions(signup);
 }

 @Test void loginRotatesSessionAndCsrfThenLogoutInvalidatesIt() throws Exception {
  var principal=new com.danielhw99.auth.security.AuthPrincipal(1L,"user@example.com","Nick");
  when(login.authenticate(any())).thenReturn(principal);
  when(remember.login(any(),anyBoolean(),any())).thenReturn(new com.danielhw99.auth.remember.RememberGrant(principal,null,null));
  var user=new com.danielhw99.user.entity.User("user@example.com","user@example.com","Nick","hash","v1",java.time.LocalDateTime.now());
  org.springframework.test.util.ReflectionTestUtils.setField(user,"id",1L);
  when(users.findById(1L)).thenReturn(java.util.Optional.of(user));
  var csrfResult=mvc.perform(get("/api/v1/auth/csrf")).andReturn();
  var session=(org.springframework.mock.web.MockHttpSession)csrfResult.getRequest().getSession(false);
  String oldId=session.getId();
  var oldToken=tools.jackson.databind.json.JsonMapper.builder().build().readTree(csrfResult.getResponse().getContentAsString()).get("token").asText();
  mvc.perform(post("/api/v1/auth/login").session(session).header("X-CSRF-TOKEN",oldToken)
    .contentType("application/json").content("{\"email\":\"user@example.com\",\"password\":\"valid long password!\"}"))
    .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("1"));
  org.assertj.core.api.Assertions.assertThat(session.getId()).isNotEqualTo(oldId);
  mvc.perform(get("/api/v1/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.email").value("user@example.com"));
  mvc.perform(post("/api/v1/auth/logout").session(session).header("X-CSRF-TOKEN",oldToken))
    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
  var fresh=mvc.perform(get("/api/v1/auth/csrf").session(session)).andReturn();
  String token=tools.jackson.databind.json.JsonMapper.builder().build().readTree(fresh.getResponse().getContentAsString()).get("token").asText();
  mvc.perform(post("/api/v1/auth/logout").session(session).header("X-CSRF-TOKEN",token))
    .andExpect(status().isNoContent()).andExpect(content().string(""))
    .andExpect(header().string("Set-Cookie",org.hamcrest.Matchers.containsString("Max-Age=0")));
  org.assertj.core.api.Assertions.assertThat(session.isInvalid()).isTrue();
  mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
 }
 @Test void expiredAuthenticatedSessionIsRejected() throws Exception {
  var principal=new com.danielhw99.auth.security.AuthPrincipal(1L,"user@example.com","Nick");
  var context=org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
  context.setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(principal,null,java.util.List.of()));
  var session=new org.springframework.mock.web.MockHttpSession();
  session.setAttribute(org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,context);
  session.setAttribute(com.danielhw99.auth.security.SessionExpiryFilter.LOGIN_AT,java.time.Instant.now().minusSeconds(43201));
  session.setAttribute(com.danielhw99.auth.security.SessionExpiryFilter.LAST_SEEN,java.time.Instant.now());
  mvc.perform(get("/api/v1/me").session(session)).andExpect(status().isUnauthorized());
  org.assertj.core.api.Assertions.assertThat(session.isInvalid()).isTrue();
 }
 @Test void loginFailureKeepsGenericErrorContract() throws Exception {
  when(login.authenticate(any())).thenThrow(new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.INVALID_CREDENTIALS));
  mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json")
   .content("{\"email\":\"user@example.com\",\"password\":\"incorrect\"}"))
   .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
 }

 @Test void rateFilterReturnsContractAndRetryAfter() throws Exception {
  doThrow(new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.RATE_LIMITED,60L)).when(limiter).request(anyString(),eq(false));
  mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json").content("{}"))
    .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After","60"))
    .andExpect(jsonPath("$.code").value("RATE_LIMITED")).andExpect(jsonPath("$.traceId").isNotEmpty());
 }

 @Test void restoreRequiresCsrfAndRejectsRequestBodies() throws Exception {
  mvc.perform(post("/api/v1/auth/session")).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/auth/session").with(csrf()).contentType("application/json").content("{}"))
   .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
 }

 @Test void restoresCookieThroughPublicCsrfProtectedEndpoint() throws Exception {
  var principal=new com.danielhw99.auth.security.AuthPrincipal(1L,"u@example.com","N");
  when(remember.restore("old")).thenReturn(new com.danielhw99.auth.remember.RememberGrant(principal,"replacement",java.time.Instant.now().plusSeconds(3600)));
  mvc.perform(post("/api/v1/auth/session").with(csrf()).cookie(new jakarta.servlet.http.Cookie("MS_REMEMBER","old")))
   .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("1")).andExpect(header().string("Set-Cookie",org.hamcrest.Matchers.containsString("MS_REMEMBER=replacement")));
 }
 @Test void failedOrConflictingRestoreDoesNotEraseNewerCookies() throws Exception {
  for(var code:new com.danielhw99.common.error.ErrorCode[]{com.danielhw99.common.error.ErrorCode.UNAUTHENTICATED,com.danielhw99.common.error.ErrorCode.CONFLICT}){
   doThrow(new com.danielhw99.common.error.ApiException(code)).when(remember).restore("old");
   mvc.perform(post("/api/v1/auth/session").with(csrf()).cookie(new jakarta.servlet.http.Cookie("MS_REMEMBER","old")))
    .andExpect(status().is(code.getStatus().value())).andExpect(header().doesNotExist("Set-Cookie"));
  }
 }

 @Test void anonymousLogoutStillRequiresCsrfAndClearsBothCookies() throws Exception {
  mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/auth/logout").with(csrf())).andExpect(status().isNoContent())
   .andExpect(header().stringValues("Set-Cookie",org.hamcrest.Matchers.hasItems(org.hamcrest.Matchers.containsString("MS_REMEMBER=;"),org.hamcrest.Matchers.containsString("JSESSIONID=;"))));
 }

 @Test void omittedNewConsentFieldsAreRejectedBeforeSignup() throws Exception {
  mvc.perform(post("/api/v1/auth/signup").with(csrf()).contentType("application/json")
   .content("""
    {"email":"new@example.com","nickname":"Nick","password":"valid password!",
     "privacyPolicyVersion":"2026-12-01","privacyAgreed":true,
     "verificationToken":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}
    """))
   .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"))
   .andExpect(jsonPath("$.fieldErrors[*].field",org.hamcrest.Matchers.hasItems("termsVersion","termsAgreed","ageConfirmed")));
  verifyNoInteractions(signup);
 }

 @Test void signupCreatesPasswordSessionAndRotatesCsrfWithRememberProof() throws Exception {
  var principal=new com.danielhw99.auth.security.AuthPrincipal(7L,"new@example.com","New User");
  when(signup.signup(any())).thenReturn(principal.profile());when(login.authenticate(any())).thenReturn(principal);
  when(remember.login(any(),eq(true),any())).thenReturn(new com.danielhw99.auth.remember.RememberGrant(principal,null,null));
  var user=new com.danielhw99.user.entity.User("new@example.com","new@example.com","New User","hash","2026-12-01",java.time.LocalDateTime.now());
  org.springframework.test.util.ReflectionTestUtils.setField(user,"id",7L);user.verifyEmail();when(users.findById(7L)).thenReturn(java.util.Optional.of(user));
  var before=mvc.perform(get("/api/v1/auth/csrf")).andReturn();
  var session=(org.springframework.mock.web.MockHttpSession)before.getRequest().getSession(false);String oldId=session.getId();
  String token=tools.jackson.databind.json.JsonMapper.builder().build().readTree(before.getResponse().getContentAsString()).get("token").asText();
  mvc.perform(post("/api/v1/auth/signup").session(session).header("X-CSRF-TOKEN",token).cookie(new jakarta.servlet.http.Cookie("MS_REMEMBER","old-browser-proof"))
    .contentType("application/json").content(validSignup()))
   .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value("7")).andExpect(jsonPath("$.email").value("new@example.com"));
  org.assertj.core.api.Assertions.assertThat(session.getId()).isNotEqualTo(oldId);
  org.assertj.core.api.Assertions.assertThat(session.getAttribute(AuthController.AUTHENTICATION_METHOD)).isEqualTo("password");
  org.assertj.core.api.Assertions.assertThat(session.getAttribute(com.danielhw99.auth.security.SessionExpiryFilter.LOGIN_AT)).isNotNull();
  org.assertj.core.api.Assertions.assertThat(session.getAttribute(com.danielhw99.auth.security.SessionExpiryFilter.LAST_SEEN)).isNotNull();
  verify(login).authenticate(new com.danielhw99.auth.dto.LoginInput("new@example.com","valid password!",true));
  verify(remember).login(principal,true,"old-browser-proof");
  mvc.perform(get("/api/v1/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value("7"));
  mvc.perform(post("/api/v1/auth/logout").session(session).header("X-CSRF-TOKEN",token)).andExpect(status().isForbidden());
  var fresh=mvc.perform(get("/api/v1/auth/csrf").session(session)).andReturn();
  String freshToken=tools.jackson.databind.json.JsonMapper.builder().build().readTree(fresh.getResponse().getContentAsString()).get("token").asText();
  org.assertj.core.api.Assertions.assertThat(freshToken).isNotEqualTo(token);
 }
 @Test void appEntryQueryRenewsAnExistingSessionAndDoesNotSetCookiesOnConflict() throws Exception {
  var principal=new com.danielhw99.auth.security.AuthPrincipal(1L,"entry@example.com","Entry",0,null,"selector");
  var user=new com.danielhw99.user.entity.User("entry@example.com","entry@example.com","Entry","hash","v1",java.time.LocalDateTime.now());
  org.springframework.test.util.ReflectionTestUtils.setField(user,"id",1L);user.verifyEmail();when(users.findById(1L)).thenReturn(java.util.Optional.of(user));
  when(login.authenticate(any())).thenReturn(principal);when(remember.login(any(),anyBoolean(),any())).thenReturn(new com.danielhw99.auth.remember.RememberGrant(principal,null,null));when(remember.sessionValid(principal)).thenReturn(true);when(remember.current(principal)).thenReturn(principal);
  var loginResult=mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json").content("{\"email\":\"entry@example.com\",\"password\":\"valid password!\"}")).andExpect(status().isOk()).andReturn();
  var session=(org.springframework.mock.web.MockHttpSession)loginResult.getRequest().getSession(false);
  mvc.perform(post("/api/v1/auth/session").session(session).with(csrf())).andExpect(status().isOk()).andExpect(header().doesNotExist("Set-Cookie"));
  verify(remember,never()).enter(any(),any());
  when(remember.enter(principal,"old")).thenReturn(new com.danielhw99.auth.remember.RememberGrant(principal,"renewed",java.time.Instant.now().plusSeconds(30L*86400)));
  mvc.perform(post("/api/v1/auth/session?entry=true").session(session).with(csrf()).cookie(new jakarta.servlet.http.Cookie("MS_REMEMBER","old")))
    .andExpect(status().isOk()).andExpect(header().string("Set-Cookie",org.hamcrest.Matchers.containsString("MS_REMEMBER=renewed")));
  doThrow(new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.CONFLICT)).when(remember).enter(principal,"old");
  mvc.perform(post("/api/v1/auth/session?entry=true").session(session).with(csrf()).cookie(new jakarta.servlet.http.Cookie("MS_REMEMBER","old")))
    .andExpect(status().isConflict()).andExpect(header().doesNotExist("Set-Cookie"));
  mvc.perform(post("/api/v1/auth/session?entry=true").session(session)).andExpect(status().isForbidden());
 }
 @Test void appEntryWithoutSessionUsesRenewingRestore() throws Exception {
  var principal=new com.danielhw99.auth.security.AuthPrincipal(1L,"entry@example.com","Entry");
  when(remember.restore("old",true)).thenReturn(new com.danielhw99.auth.remember.RememberGrant(principal,"renewed",java.time.Instant.now().plusSeconds(30L*86400)));
  mvc.perform(post("/api/v1/auth/session?entry=true").with(csrf()).cookie(new jakarta.servlet.http.Cookie("MS_REMEMBER","old")))
    .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("1"));
  verify(remember).restore("old",true);verify(remember,never()).restore("old");
 }
 private static String validSignup(){return """
  {"email":"new@example.com","nickname":"New User","password":"valid password!",
   "privacyPolicyVersion":"2026-12-01","privacyAgreed":true,
   "termsVersion":"2026-12-01","termsAgreed":true,"ageConfirmed":true,
   "verificationToken":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}
  """;}

 @Test void signupFailuresDoNotCreateAuthenticationOrInvokePasswordLogin() throws Exception {
  for(var code:new com.danielhw99.common.error.ErrorCode[]{com.danielhw99.common.error.ErrorCode.VALIDATION,com.danielhw99.common.error.ErrorCode.EMAIL_ALREADY_EXISTS,com.danielhw99.common.error.ErrorCode.CONFLICT}){
   doThrow(new com.danielhw99.common.error.ApiException(code)).when(signup).signup(any());
   var session=new org.springframework.mock.web.MockHttpSession();String before=session.getId();
   mvc.perform(post("/api/v1/auth/signup").session(session).with(csrf()).contentType("application/json").content(validSignup()))
    .andExpect(status().is(code.getStatus().value())).andExpect(jsonPath("$.code").value(code.name())).andExpect(header().doesNotExist("Set-Cookie"));
   org.assertj.core.api.Assertions.assertThat(session.getId()).isEqualTo(before);
   org.assertj.core.api.Assertions.assertThat(session.getAttribute(org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY)).isNull();
  }
  verifyNoInteractions(login,remember);
 }
 @Test void failureAfterSignupCommitDoesNotRetryCreationAndPasswordLoginCanRecover() throws Exception {
  var principal=new com.danielhw99.auth.security.AuthPrincipal(7L,"new@example.com","New User");
  when(signup.signup(any())).thenReturn(principal.profile());
  when(login.authenticate(any())).thenThrow(new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.UNAUTHENTICATED)).thenReturn(principal);
  when(remember.login(any(),anyBoolean(),any())).thenReturn(new com.danielhw99.auth.remember.RememberGrant(principal,null,null));
  var session=new org.springframework.mock.web.MockHttpSession();String before=session.getId();
  mvc.perform(post("/api/v1/auth/signup").session(session).with(csrf()).contentType("application/json").content(validSignup()))
   .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  org.assertj.core.api.Assertions.assertThat(session.getId()).isEqualTo(before);
  org.assertj.core.api.Assertions.assertThat(session.getAttribute(org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY)).isNull();
  var order=org.mockito.Mockito.inOrder(signup,login);order.verify(signup).signup(any());order.verify(login).authenticate(any());verifyNoInteractions(remember);
  mvc.perform(post("/api/v1/auth/login").session(session).with(csrf()).contentType("application/json").content("{\"email\":\"new@example.com\",\"password\":\"valid password!\"}"))
   .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("7"));
  org.assertj.core.api.Assertions.assertThat(session.getId()).isNotEqualTo(before);verify(signup,times(1)).signup(any());
 }
 @Test void duplicateSignupDoesNotReplaceTheAlreadyCreatedSession() throws Exception {
  var principal=new com.danielhw99.auth.security.AuthPrincipal(7L,"new@example.com","New User");
  when(signup.signup(any())).thenReturn(principal.profile()).thenThrow(new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.EMAIL_ALREADY_EXISTS));
  when(login.authenticate(any())).thenReturn(principal);when(remember.login(any(),eq(true),any())).thenReturn(new com.danielhw99.auth.remember.RememberGrant(principal,null,null));
  var user=new com.danielhw99.user.entity.User("new@example.com","new@example.com","New User","hash","2026-12-01",java.time.LocalDateTime.now());org.springframework.test.util.ReflectionTestUtils.setField(user,"id",7L);user.verifyEmail();when(users.findById(7L)).thenReturn(java.util.Optional.of(user));
  var session=new org.springframework.mock.web.MockHttpSession();mvc.perform(post("/api/v1/auth/signup").session(session).with(csrf()).contentType("application/json").content(validSignup())).andExpect(status().isCreated());String id=session.getId();
  var fresh=mvc.perform(get("/api/v1/auth/csrf").session(session)).andReturn();String token=tools.jackson.databind.json.JsonMapper.builder().build().readTree(fresh.getResponse().getContentAsString()).get("token").asText();
  mvc.perform(post("/api/v1/auth/signup").session(session).header("X-CSRF-TOKEN",token).contentType("application/json").content(validSignup())).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
  org.assertj.core.api.Assertions.assertThat(session.getId()).isEqualTo(id);mvc.perform(get("/api/v1/me").session(session)).andExpect(status().isOk());verify(login,times(1)).authenticate(any());
 }

 @Test void logoutAllRequiresAuthenticationAndCsrf() throws Exception {
  mvc.perform(post("/api/v1/auth/logout-all").with(csrf())).andExpect(status().isUnauthorized());
  mvc.perform(post("/api/v1/auth/logout-all")).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/auth/logout-all").with(csrf().useInvalidToken())).andExpect(status().isForbidden());
 }
 @Test void logoutAllEndsCurrentSessionAndClearsBothCookies() throws Exception {
  var principal=new com.danielhw99.auth.security.AuthPrincipal(1L,"user@example.com","Nick");
  var user=new com.danielhw99.user.entity.User("user@example.com","user@example.com","Nick","hash","v1",java.time.LocalDateTime.now());
  org.springframework.test.util.ReflectionTestUtils.setField(user,"id",1L);
  when(users.findById(1L)).thenReturn(java.util.Optional.of(user));
  var session=new org.springframework.mock.web.MockHttpSession();
  var context=org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
  context.setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(principal,null,java.util.List.of()));
  session.setAttribute(org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,context);
  session.setAttribute(com.danielhw99.auth.security.SessionExpiryFilter.LOGIN_AT,java.time.Instant.now());
  session.setAttribute(com.danielhw99.auth.security.SessionExpiryFilter.LAST_SEEN,java.time.Instant.now());
  mvc.perform(post("/api/v1/auth/logout-all").session(session).with(csrf())
    .contentType("application/x-www-form-urlencoded").content("unwanted=1")
    .with(request->{try{request.getInputStream().readAllBytes();}catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}return request;}))
    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
  verify(remember,never()).logoutAll(any());
  org.assertj.core.api.Assertions.assertThat(session.isInvalid()).isFalse();
  mvc.perform(post("/api/v1/auth/logout-all").session(session).with(csrf()))
    .andExpect(status().isNoContent()).andExpect(content().string(""))
    .andExpect(cookie().maxAge("JSESSIONID",0)).andExpect(cookie().maxAge("MS_REMEMBER",0));
  verify(remember).logoutAll(principal);
  org.assertj.core.api.Assertions.assertThat(session.isInvalid()).isTrue();
  mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
 }
}
