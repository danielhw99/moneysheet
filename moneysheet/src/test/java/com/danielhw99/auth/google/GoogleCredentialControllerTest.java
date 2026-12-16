package com.danielhw99.auth.google;
import java.net.URI;
import java.time.Clock;
import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.common.error.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
class GoogleCredentialControllerTest {
 GoogleFlowStore flows;GoogleCredentialAttempts attempts;GoogleCredentialVerifier verifier;GoogleAccountService accounts;AuthController auth;GoogleCredentialController controller;MockHttpServletRequest request;MockHttpServletResponse response;
 @BeforeEach void setup(){
  flows=new GoogleFlowStore(Clock.systemUTC());attempts=new GoogleCredentialAttempts(flows);verifier=mock(GoogleCredentialVerifier.class);accounts=mock(GoogleAccountService.class);auth=mock(AuthController.class);
  controller=new GoogleCredentialController(attempts,verifier,new GoogleProperties(true,"client-id","secret",URI.create("http://localhost/api/v1/auth/google/callback")),flows,accounts,auth,mock(GoogleProfileImageService.class),new BannerProperties(),new AuthRateLimiter(Clock.systemUTC()));request=new MockHttpServletRequest();response=new MockHttpServletResponse();
 }
 @Test void signupAndExistingEmailUseExistingResultWithoutAutomaticLink(){
  var start=controller.start(new GoogleCredentialController.Start(true),null,request,response);var identity=new GoogleIdentity("subject","person@gmail.com",true);
  when(verifier.verify("credential",start.nonce())).thenReturn(new GoogleCredentialVerifier.Verified(identity,null));controller.credential(new GoogleCredentialController.Credential(start.attemptId(),"credential"),null,request,response);
  assertThat(flows.result(request.getSession(),false).status()).isEqualTo("signup_required");assertThat(flows.result(request.getSession(),false).rememberMe()).isTrue();
  assertThatThrownBy(()->controller.credential(new GoogleCredentialController.Credential(start.attemptId(),"credential"),null,request,response)).isInstanceOf(ApiException.class);
  var second=controller.start(new GoogleCredentialController.Start(false),null,request,response);when(verifier.verify("other",second.nonce())).thenReturn(new GoogleCredentialVerifier.Verified(identity,null));when(accounts.emailExists(identity.email())).thenReturn(true);
  controller.credential(new GoogleCredentialController.Credential(second.attemptId(),"other"),null,request,response);assertThat(flows.result(request.getSession(),false).status()).isEqualTo("link_required");org.mockito.Mockito.verify(accounts,org.mockito.Mockito.never()).link(any(),org.mockito.ArgumentMatchers.anyLong(),any());
 }
 @Test void linkedUserEstablishesExistingRememberedSession(){
  var start=controller.start(new GoogleCredentialController.Start(true),null,request,response);var identity=new GoogleIdentity("subject","person@gmail.com",true);var principal=new AuthPrincipal(7L,"person@gmail.com","Name",0);
  when(verifier.verify("credential",start.nonce())).thenReturn(new GoogleCredentialVerifier.Verified(identity,null));when(accounts.signIn(identity)).thenReturn(principal);controller.credential(new GoogleCredentialController.Credential(start.attemptId(),"credential"),null,request,response);verify(auth).establishGoogle(eq(principal),eq(true),eq(request),eq(response));assertThat(flows.result(request.getSession(),false)).isNull();
 }
 @Test void cancellationDuringVerificationRejectsLateResult(){
  var start=controller.start(new GoogleCredentialController.Start(false),null,request,response);when(verifier.verify("credential",start.nonce())).thenAnswer(invocation->{attempts.cancel(request.getSession(),start.attemptId());return new GoogleCredentialVerifier.Verified(new GoogleIdentity("subject","person@gmail.com",true),null);});
  assertThatThrownBy(()->controller.credential(new GoogleCredentialController.Credential(start.attemptId(),"credential"),null,request,response)).isInstanceOf(ApiException.class);org.mockito.Mockito.verifyNoInteractions(auth);assertThat(flows.result(request.getSession(),false)).isNull();
 }
 @Test void anApplicationLoginCreatedAfterStartIsPreserved(){
  var start=controller.start(new GoogleCredentialController.Start(false),null,request,response);var context=org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();context.setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(new AuthPrincipal(7L,"existing@gmail.com","Existing",0),null,java.util.List.of()));request.getSession().setAttribute("SPRING_SECURITY_CONTEXT",context);
  assertThatThrownBy(()->controller.credential(new GoogleCredentialController.Credential(start.attemptId(),"credential"),null,request,response)).isInstanceOf(ApiException.class);assertThat(request.getSession().getAttribute("SPRING_SECURITY_CONTEXT")).isSameAs(context);org.mockito.Mockito.verifyNoInteractions(verifier,auth);
 }

}
