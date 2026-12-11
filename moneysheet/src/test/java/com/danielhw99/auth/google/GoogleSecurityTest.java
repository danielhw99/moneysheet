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
 @Configuration @EnableWebMvc @Import({SecurityConfiguration.class,SecurityErrorWriter.class,GoogleSecurityConfiguration.class,GoogleSecurityConfigurer.class,GoogleController.class,GoogleFlowStore.class})
 static class Config {
  @Bean JsonMapper mapper(){return JsonMapper.builder().build();}
  @Bean AuthRateLimiter limiter(Clock clock){return new AuthRateLimiter(clock);}
  @Bean UserRepository users(){return mock(UserRepository.class);}
  @Bean RememberLoginService remember(){return mock(RememberLoginService.class);}
  @Bean GoogleProfileImageService images(){return mock(GoogleProfileImageService.class);}
  @Bean GoogleAccountService accounts(){return mock(GoogleAccountService.class);}
  @Bean AccountService accountService(){return mock(AccountService.class);}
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
  assertThat(flows.result(result.getRequest().getSession(),false).status()).isEqualTo("error");
 }
 @Test void unauthenticatedAccountMutationStaysProtected()throws Exception {
  mvc.perform(post("/api/v1/me/google-deletion").with(csrf())).andExpect(status().isUnauthorized());
  mvc.perform(get("/api/v1/me/authentication-methods")).andExpect(status().isUnauthorized());
 }
 @Test void profilePreviewOnlyComesFromThePendingSignupSession()throws Exception {
  var session=new MockHttpSession();var identity=new GoogleIdentity("subject","person@gmail.com",true,"Google Name",new byte[]{1,2,3});
  flows.result(session,"signup_required",identity,null,0,false);
  var response=mvc.perform(get("/api/v1/auth/google/status").session(session)).andExpect(status().isOk()).andReturn().getResponse();
  assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
  assertThat(response.getContentAsString()).contains("Google Name","data:image/jpeg;base64,AQID").doesNotContain("googleusercontent.com");
  var other=mvc.perform(get("/api/v1/auth/google/status").session(new MockHttpSession())).andReturn().getResponse().getContentAsString();
  assertThat(other).doesNotContain("Google Name","data:image/jpeg");
  flows.result(session,"reauthenticated",identity,7L,0,false);
  var proof=mvc.perform(get("/api/v1/auth/google/status").session(session)).andReturn().getResponse().getContentAsString();
  assertThat(proof).doesNotContain("Google Name","data:image/jpeg");
 }
 @Test void disabledFeatureDoesNotExposePendingProfileHints(){
  var controller=new GoogleController(new GoogleProperties(false,null,null,null),mock(GoogleAccountService.class),flows,mock(AuthController.class),mock(AccountService.class),new BannerProperties());
  var request=new org.springframework.mock.web.MockHttpServletRequest();var session=new MockHttpSession();request.setSession(session);
  flows.result(session,"signup_required",new GoogleIdentity("subject","person@gmail.com",true,"Name",new byte[]{1}),null,0,false);
  var result=controller.status(request,new org.springframework.mock.web.MockHttpServletResponse());
  assertThat(result.name()).isNull();assertThat(result.hasPhoto()).isFalse();assertThat(result.photoDataUrl()).isNull();
 }
}
