package com.danielhw99.auth.google;
import java.net.URI;
import java.time.Clock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.dto.LoginInput;
import com.danielhw99.auth.remember.RememberCookies;
import com.danielhw99.auth.remember.RememberGrant;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.auth.service.LoginService;
import com.danielhw99.auth.service.SignupService;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
class GoogleSessionConcurrencyTest {
 @ParameterizedTest @ValueSource(booleans={false,true})
 void gisCannotOverwritePasswordLoginOrRestorationWhileIdentityIsBeingSaved(boolean restore)throws Exception{
  var clock=Clock.systemUTC();var session=new MockHttpSession();var contexts=spy(new HttpSessionSecurityContextRepository());
  var remember=mock(RememberLoginService.class);var login=mock(LoginService.class);var first=new AuthPrincipal(1L,"first@example.com","First");
  var grant=new RememberGrant(first,null,null);when(login.authenticate(any())).thenReturn(first);when(remember.login(eq(first),eq(false),isNull())).thenReturn(grant);when(remember.restore(null)).thenReturn(grant);
  var auth=new AuthController(mock(SignupService.class),login,contexts,new HttpSessionCsrfTokenRepository(),clock,false,remember,new RememberCookies(false,clock));
  var flows=new GoogleFlowStore(clock);var verifier=mock(GoogleCredentialVerifier.class);var accounts=mock(GoogleAccountService.class);
  var gis=new GoogleCredentialController(new GoogleCredentialAttempts(flows),verifier,new GoogleProperties(true,"client","secret",URI.create("http://localhost/api/v1/auth/google/callback")),flows,accounts,auth,mock(GoogleProfileImageService.class),new BannerProperties(),mock(AuthRateLimiter.class));
  var started=gis.start(new GoogleCredentialController.Start(false),null,request(session),new MockHttpServletResponse());
  var saving=new CountDownLatch(1);var release=new CountDownLatch(1);var verified=new CountDownLatch(1);var finishVerification=new CountDownLatch(1);
  doAnswer(call->{assertThat(Thread.holdsLock(session)).isTrue();saving.countDown();assertThat(release.await(5,TimeUnit.SECONDS)).isTrue();return call.callRealMethod();}).when(contexts).saveContext(any(),any(),any());
  when(verifier.verify(any(),any())).thenAnswer(call->{verified.countDown();assertThat(finishVerification.await(5,TimeUnit.SECONDS)).isTrue();return new GoogleCredentialVerifier.Verified(new GoogleIdentity("second","second@gmail.com",true),null);});
  var pool=Executors.newFixedThreadPool(2);
  try{
   var secondRequest=pool.submit(()->{try{gis.credential(new GoogleCredentialController.Credential(started.attemptId(),"credential"),null,request(session),new MockHttpServletResponse());}finally{SecurityContextHolder.clearContext();}});
   assertThat(verified.await(5,TimeUnit.SECONDS)).isTrue();
   var firstRequest=pool.submit(()->{try{return restore?auth.restore(false,request(session),new MockHttpServletResponse()):auth.login(new LoginInput("first@example.com","password",false),request(session),new MockHttpServletResponse());}finally{SecurityContextHolder.clearContext();}});
   assertThat(saving.await(5,TimeUnit.SECONDS)).isTrue();verifyNoInteractions(accounts);finishVerification.countDown();release.countDown();firstRequest.get(5,TimeUnit.SECONDS);
   assertThatThrownBy(()->secondRequest.get(5,TimeUnit.SECONDS)).hasCauseInstanceOf(ApiException.class).satisfies(error->assertThat(((ApiException)error.getCause()).getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
   var stored=(SecurityContext)session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);assertThat(stored.getAuthentication().getPrincipal()).isEqualTo(first);verifyNoInteractions(accounts);
  }finally{release.countDown();finishVerification.countDown();pool.shutdownNow();SecurityContextHolder.clearContext();}
 }
 private MockHttpServletRequest request(MockHttpSession session){var request=new MockHttpServletRequest();request.setSession(session);return request;}
}
