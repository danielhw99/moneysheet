package com.danielhw99.auth.google;
import java.io.Serializable;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

@Component
public class GoogleFlowStore implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
 private static final String FLOW=GoogleFlowStore.class.getName()+".flow";
 private static final String RESULT=GoogleFlowStore.class.getName()+".result";
 private static final String ATTEMPT=GoogleFlowStore.class.getName()+".attempt";
 private static final String AUTHORIZATION=GoogleFlowStore.class.getName()+".authorization";
 static final String CALLBACK_FLOW=GoogleFlowStore.class.getName()+".callbackFlow";
 private final Clock clock;
 public GoogleFlowStore(Clock clock){this.clock=clock;}
 public enum Protocol { OIDC, GIS }
 public record Flow(String id,String purpose,Long owner,long version,boolean rememberMe,Instant expires,Protocol protocol,String loginHint) implements Serializable {
  @Override public String toString(){return "Flow[REDACTED]";}
 }
 private record Authorization(String id,OAuth2AuthorizationRequest request) implements Serializable { }
 public record Result(String status,GoogleIdentity identity,Long owner,long version,boolean rememberMe,Instant expires,String id) implements Serializable {
  @Override public String toString(){return "Result[REDACTED]";}
 }
 public void begin(HttpSession session,String purpose,Long owner,long version,boolean rememberMe) {
  begin(session,purpose,owner,version,rememberMe,Protocol.OIDC);
 }
 public void begin(HttpSession session,String purpose,Long owner,long version,boolean rememberMe,Protocol protocol) {
  begin(session,purpose,owner,version,rememberMe,protocol,null);
 }
 public void begin(HttpSession session,String purpose,Long owner,long version,boolean rememberMe,Protocol protocol,String loginHint) {
  synchronized(session){clear(session);String id=UUID.randomUUID().toString();session.setAttribute(ATTEMPT,id);session.setAttribute(FLOW,new Flow(id,purpose,owner,version,rememberMe,clock.instant().plusSeconds(600),protocol,loginHint));}
 }
 public Flow flow(HttpSession session,boolean consume) {
  if(session==null)throw new ApiException(ErrorCode.UNAUTHENTICATED);
  synchronized(session){Object value=session.getAttribute(FLOW);
   if(!(value instanceof Flow flow)||!current(session,flow))throw new ApiException(ErrorCode.UNAUTHENTICATED);
   if(consume)session.removeAttribute(FLOW);return flow;}
 }
 public boolean current(HttpSession session,Flow expected){
  if(session==null||expected==null)return false;
  synchronized(session){try{return expected.id().equals(session.getAttribute(ATTEMPT))&&clock.instant().isBefore(expected.expires());}catch(IllegalStateException invalid){return false;}}
 }
 public void result(HttpSession session,Flow expected,String status,GoogleIdentity identity,Long owner,long version,boolean rememberMe) {
  synchronized(session){if(!current(session,expected))throw new ApiException(ErrorCode.UNAUTHENTICATED);
   session.setAttribute(RESULT,new Result(status,identity,owner,version,rememberMe,clock.instant().plusSeconds(300),UUID.randomUUID().toString()));
   session.removeAttribute(FLOW);session.removeAttribute(AUTHORIZATION);session.removeAttribute(ATTEMPT);}
 }
 public Result result(HttpSession session,boolean consume) {
  if(session==null)return null;
  synchronized(session){Object value=session.getAttribute(RESULT);if(consume)session.removeAttribute(RESULT);
   if(!(value instanceof Result result))return null;
   if(!clock.instant().isBefore(result.expires())){session.removeAttribute(RESULT);return null;}return result;}
 }
 public void clear(HttpSession session){if(session!=null)synchronized(session){session.removeAttribute(FLOW);session.removeAttribute(RESULT);session.removeAttribute(ATTEMPT);session.removeAttribute(AUTHORIZATION);}}
 @Override public void saveAuthorizationRequest(OAuth2AuthorizationRequest value,HttpServletRequest request,HttpServletResponse response){
  var session=request.getSession(false);if(session==null)throw new ApiException(ErrorCode.UNAUTHENTICATED);
  synchronized(session){
   if(value==null){removeAuthorizationRequest(request,response);return;}
   var expected=(Flow)request.getAttribute(CALLBACK_FLOW);
   if(!current(session,expected)||expected.protocol()!=Protocol.OIDC)throw new ApiException(ErrorCode.UNAUTHENTICATED);
   session.setAttribute(AUTHORIZATION,new Authorization(expected.id(),value));
  }
 }
 @Override public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request){
  var session=request.getSession(false);if(session==null)return null;
  synchronized(session){
   Object stored=session.getAttribute(AUTHORIZATION),value=session.getAttribute(FLOW);
   if(!(stored instanceof Authorization auth)||!(value instanceof Flow flow)||flow.protocol()!=Protocol.OIDC||!current(session,flow)||!auth.id().equals(flow.id())||!auth.request().getState().equals(request.getParameter("state")))return null;
   request.setAttribute(CALLBACK_FLOW,flow);return auth.request();
  }
 }
 @Override public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,HttpServletResponse response){
  var session=request.getSession(false);if(session==null)return null;
  synchronized(session){var value=loadAuthorizationRequest(request);if(value!=null)session.removeAttribute(AUTHORIZATION);return value;}
 }
}
