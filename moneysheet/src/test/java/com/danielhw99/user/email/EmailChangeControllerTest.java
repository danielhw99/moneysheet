package com.danielhw99.user.email;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.google.GoogleFlowStore;
import com.danielhw99.auth.google.GoogleIdentity;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
class EmailChangeControllerTest {
 final EmailChangeService service=mock(EmailChangeService.class);
 final AuthController auth=mock(AuthController.class);
 final GoogleFlowStore flows=new GoogleFlowStore(Clock.systemUTC());
 final EmailChangeController controller=new EmailChangeController(service,flows,auth);
 final AuthPrincipal principal=new AuthPrincipal(7L,"old@example.com","Nick",2);
 final MockHttpServletRequest request=new MockHttpServletRequest();
 final MockHttpServletResponse response=new MockHttpServletResponse();
 final GoogleIdentity identity=new GoogleIdentity("subject","google@example.com",true,"Google",null);
 void result(String status,long owner,long version){var session=request.getSession();flows.begin(session,"email_change",owner,version,false);flows.result(session,flows.flow(session,true),status,identity,owner,version,false);}
 @Test void googleProofIsConsumedOnlyAfterChallengeSuccess(){result("email_change_verified",7L,2);controller.request(principal,new EmailChangeInputs.Request("new@example.com",null),request,response);verify(service).request(principal,"new@example.com",null,identity);assertThat(flows.result(request.getSession(),false)).isNull();assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");}
 @Test void failedRequestKeepsFreshProofForRetry(){result("email_change_verified",7L,2);when(service.request(any(),any(),any(),any())).thenThrow(new ApiException(ErrorCode.INTERNAL_ERROR));assertThatThrownBy(()->controller.request(principal,new EmailChangeInputs.Request("new@example.com",null),request,response)).isInstanceOf(ApiException.class);assertThat(flows.result(request.getSession(),false)).isNotNull();}
 @Test void otherPurposeOwnerAndVersionAreNotPassedAsIdentity(){for(String status:new String[]{"reauthenticated","signup_required"}){result(status,7L,2);controller.request(principal,new EmailChangeInputs.Request("new@example.com","password"),request,response);}result("email_change_verified",8L,2);controller.request(principal,new EmailChangeInputs.Request("new@example.com","password"),request,response);result("email_change_verified",7L,1);controller.request(principal,new EmailChangeInputs.Request("new@example.com","password"),request,response);verify(service,times(4)).request(principal,"new@example.com","password",null);}
 @Test void successfulChangeUsesLocalLogoutAndNeverRelogins(){controller.change(principal,new EmailChangeInputs.Change("new@example.com","a".repeat(43)),request,response);var ordered=inOrder(service,auth);ordered.verify(service).change(principal,"new@example.com","a".repeat(43));ordered.verify(auth).logout(request,response);verifyNoMoreInteractions(auth);}
 @Test void failedChangeDoesNotLogout(){doThrow(new ApiException(ErrorCode.VALIDATION)).when(service).change(any(),any(),any());assertThatThrownBy(()->controller.change(principal,new EmailChangeInputs.Change("new@example.com","a".repeat(43)),request,response)).isInstanceOf(ApiException.class);verifyNoInteractions(auth);}
}
