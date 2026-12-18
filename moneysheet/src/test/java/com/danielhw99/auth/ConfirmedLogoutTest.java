package com.danielhw99.auth;
import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.dto.ConfirmedLogoutInput;
import com.danielhw99.auth.remember.RememberCookies;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
class ConfirmedLogoutTest {
 final RememberLoginService remember=mock(RememberLoginService.class);
 final RememberCookies cookies=mock(RememberCookies.class);
 final AuthController controller=new AuthController(null,null,null,null,Clock.systemUTC(),false,remember,cookies);
 final AuthPrincipal owner=new AuthPrincipal(7L,"test@example.com","User");
 MockHttpServletRequest authenticated(){
  var request=new MockHttpServletRequest();request.getSession();
  SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(owner,null,List.of()));
  return request;
 }
 @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
 @Test void mismatchedAccountCannotRevokeSessions(){
  var request=authenticated();var session=request.getSession();
  assertThatThrownBy(()->controller.logoutAllConfirmed(new ConfirmedLogoutInput(new ApiId(8L)),request,new MockHttpServletResponse()))
   .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.CONFLICT);
  assertThat(request.getSession()).isSameAs(session);
  verifyNoInteractions(remember,cookies);
 }
 @Test void matchingAccountRevokesAndEndsSession(){
  var request=authenticated();
  controller.logoutAllConfirmed(new ConfirmedLogoutInput(new ApiId(7L)),request,new MockHttpServletResponse());
  verify(remember).logoutAll(owner);
  assertThat(request.getSession(false)).isNull();
 }
 @Test void missingSessionCannotRevoke(){
  assertThatThrownBy(()->controller.logoutAllConfirmed(new ConfirmedLogoutInput(new ApiId(7L)),new MockHttpServletRequest(),new MockHttpServletResponse()))
   .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.UNAUTHENTICATED);
  verifyNoInteractions(remember,cookies);
 }
}
