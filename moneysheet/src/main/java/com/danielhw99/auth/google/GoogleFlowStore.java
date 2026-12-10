package com.danielhw99.auth.google;
import java.io.Serializable;
import java.time.Clock;
import java.time.Instant;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
@Component
public class GoogleFlowStore {
 private static final String FLOW=GoogleFlowStore.class.getName()+".flow";
 private static final String RESULT=GoogleFlowStore.class.getName()+".result";
 private final Clock clock;
 public GoogleFlowStore(Clock clock){this.clock=clock;}
 public record Flow(String purpose,Long owner,long version,boolean rememberMe,Instant expires) implements Serializable { }
 public record Result(String status,GoogleIdentity identity,Long owner,long version,boolean rememberMe,Instant expires) implements Serializable {
  @Override public String toString(){return "Result[REDACTED]";}
 }
 public void begin(HttpSession session,String purpose,Long owner,long version,boolean rememberMe) {
  synchronized(session){session.removeAttribute(RESULT);session.setAttribute(FLOW,new Flow(purpose,owner,version,rememberMe,clock.instant().plusSeconds(600)));}
 }
 public Flow flow(HttpSession session,boolean consume) {
  if(session==null)throw new ApiException(ErrorCode.UNAUTHENTICATED);
  synchronized(session){Object value=session.getAttribute(FLOW);if(consume)session.removeAttribute(FLOW);
   if(!(value instanceof Flow flow)||!clock.instant().isBefore(flow.expires()))throw new ApiException(ErrorCode.UNAUTHENTICATED);return flow;}
 }
 public void result(HttpSession session,String status,GoogleIdentity identity,Long owner,long version,boolean rememberMe) {
  session.setAttribute(RESULT,new Result(status,identity,owner,version,rememberMe,clock.instant().plusSeconds(300)));
 }
 public Result result(HttpSession session,boolean consume) {
  if(session==null)return null;
  synchronized(session){Object value=session.getAttribute(RESULT);if(consume)session.removeAttribute(RESULT);
   if(!(value instanceof Result result))return null;
   if(!clock.instant().isBefore(result.expires())){session.removeAttribute(RESULT);return null;}return result;}
 }
 public void clear(HttpSession session){if(session!=null)synchronized(session){session.removeAttribute(FLOW);session.removeAttribute(RESULT);}}
}
