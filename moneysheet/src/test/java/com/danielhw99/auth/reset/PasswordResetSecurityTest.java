package com.danielhw99.auth.reset;

import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.auth.security.SecurityConfiguration;
import com.danielhw99.auth.security.SecurityErrorWriter;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitConfig(PasswordResetSecurityTest.Config.class) @WebAppConfiguration
class PasswordResetSecurityTest {
 @Configuration @EnableWebMvc @Import({SecurityConfiguration.class,SecurityErrorWriter.class,PasswordResetController.class})
 static class Config {
  @Bean JsonMapper mapper(){return JsonMapper.builder().build();}
  @Bean AuthRateLimiter limiter(Clock clock){return new AuthRateLimiter(clock);}
  @Bean UserRepository users(){return mock(UserRepository.class);}
  @Bean RememberLoginService remember(){return mock(RememberLoginService.class);}
  @Bean PasswordResetService reset(){return mock(PasswordResetService.class);}
  @Bean BannerProperties banners(){return new BannerProperties();}
 }
 @Autowired WebApplicationContext context;
 @Autowired PasswordResetService service;
 MockMvc mvc;
 @BeforeEach void setup(){reset(service);mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();}
 @Test void anonymousRecoveryEndpointsStillRequireCsrf()throws Exception{
  for(String suffix:new String[]{"","/confirmations","/completion"})
   mvc.perform(post("/api/v1/auth/password-resets"+suffix).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  verifyNoInteractions(service);
 }
 @Test void allThreeStepsAreAvailableWithoutAnAppLogin()throws Exception{
  when(service.request(anyString())).thenReturn(new PasswordResetService.Sent("11111111-1111-4111-8111-111111111111",Instant.now().plusSeconds(600),60));
  when(service.confirm(anyString(),anyString(),anyString())).thenReturn(new PasswordResetService.Verified("a".repeat(43),Instant.now().plusSeconds(600)));
  mvc.perform(post("/api/v1/auth/password-resets").with(csrf()).contentType("application/json").content("{\"email\":\"person@example.com\"}")).andExpect(status().isOk());
  mvc.perform(post("/api/v1/auth/password-resets/confirmations").with(csrf()).contentType("application/json").content("{\"email\":\"person@example.com\",\"challengeId\":\"11111111-1111-4111-8111-111111111111\",\"code\":\"123456\"}")).andExpect(status().isOk());
  mvc.perform(post("/api/v1/auth/password-resets/completion").with(csrf()).contentType("application/json").content("{\"email\":\"person@example.com\",\"verificationToken\":\""+"a".repeat(43)+"\",\"newPassword\":\"DifferentSecret123\"}")).andExpect(status().isNoContent());
  verify(service).reset("person@example.com","a".repeat(43),"DifferentSecret123");
 }
 @Test void recoverySendUsesExistingIpLimit()throws Exception{
  for(int i=0;i<10;i++)mvc.perform(post("/api/v1/auth/password-resets").with(csrf()).with(req->{req.setRemoteAddr("192.0.2.80");return req;}).contentType("application/json").content("{\"email\":\"person@example.com\"}")).andExpect(status().isOk());
  mvc.perform(post("/api/v1/auth/password-resets").with(csrf()).with(req->{req.setRemoteAddr("192.0.2.80");return req;}).contentType("application/json").content("{\"email\":\"person@example.com\"}")).andExpect(status().isTooManyRequests());
  verify(service,times(10)).request(anyString());
 }
}
