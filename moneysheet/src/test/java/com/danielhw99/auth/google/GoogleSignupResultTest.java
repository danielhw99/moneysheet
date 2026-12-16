package com.danielhw99.auth.google;
import java.net.URI;
import java.time.Clock;
import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.service.AccountService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
class GoogleSignupResultTest {
 GoogleFlowStore flows=new GoogleFlowStore(Clock.systemUTC());GoogleAccountService accounts=mock(GoogleAccountService.class);AuthController auth=mock(AuthController.class);
 GoogleController controller=new GoogleController(new GoogleProperties(true,"client","secret",URI.create("http://localhost/api/v1/auth/google/callback")),accounts,flows,auth,mock(AccountService.class),new BannerProperties());
 MockHttpServletRequest request=new MockHttpServletRequest();MockHttpServletResponse response=new MockHttpServletResponse();
 GoogleIdentity put(String subject){var identity=new GoogleIdentity(subject,subject+"@gmail.com",true);var session=request.getSession();flows.begin(session,"login",null,0,false);flows.result(session,flows.flow(session,true),"signup_required",identity,null,0,false);return identity;}
 GoogleInputs.Signup input(String id){return new GoogleInputs.Signup("Name",true,"2026-12-01",true,"2026-12-01",true,null,false,id);}
 @Test void rejectsAResultReplacedByAnotherTabsGoogleIdentity(){
  put("first");String shown=controller.status(request,response).resultId();put("second");String current=controller.status(request,response).resultId();assertThat(current).isNotEqualTo(shown);
  assertThatThrownBy(()->controller.signup(input(shown),request,response)).isInstanceOfSatisfying(ApiException.class,error->assertThat(error.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));verifyNoInteractions(accounts,auth);assertThat(controller.status(request,response).resultId()).isEqualTo(current);
 }
 @Test void acceptsTheDisplayedResultAndConsumesItOnlyAfterSignup(){
  var identity=put("first");String shown=controller.status(request,response).resultId();var input=input(shown);var principal=new AuthPrincipal(7L,"first@gmail.com","Name");when(accounts.signup(identity,input)).thenReturn(principal);
  controller.signup(input,request,response);verify(accounts).signup(identity,input);verify(auth).establishGoogle(any(),org.mockito.ArgumentMatchers.eq(false),org.mockito.ArgumentMatchers.eq(request),org.mockito.ArgumentMatchers.eq(response));assertThat(flows.result(request.getSession(),false)).isNull();
 }
 @Test void missingResultIdentifierCannotCreateAnAccount(){
  put("first");assertThatThrownBy(()->controller.signup(input(null),request,response)).isInstanceOf(ApiException.class);verifyNoInteractions(accounts,auth);
 }
}
