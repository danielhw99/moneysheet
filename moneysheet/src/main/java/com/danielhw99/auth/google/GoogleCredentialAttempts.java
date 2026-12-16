package com.danielhw99.auth.google;

import java.io.Serializable;
import java.security.SecureRandom;
import java.util.Base64;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

@Component
public class GoogleCredentialAttempts {
 private static final String KEY=GoogleCredentialAttempts.class.getName();
 private final SecureRandom random=new SecureRandom();
 private final GoogleFlowStore flows;
 public GoogleCredentialAttempts(GoogleFlowStore flows){this.flows=flows;}
 public record Challenge(GoogleFlowStore.Flow flow,String nonce) implements Serializable {
  @Override public String toString(){return "Challenge[REDACTED]";}
 }
 public Challenge begin(HttpSession session,boolean rememberMe){
  synchronized(session){flows.begin(session,"login",null,0,rememberMe,GoogleFlowStore.Protocol.GIS);var bytes=new byte[32];random.nextBytes(bytes);
   var challenge=new Challenge(flows.flow(session,false),Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));session.setAttribute(KEY,challenge);return challenge;}
 }
 public Challenge current(HttpSession session,String id){
  if(session==null)throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
  synchronized(session){try{Object value=session.getAttribute(KEY);
   if(!(value instanceof Challenge challenge)||!challenge.flow().id().equals(id)||!flows.current(session,challenge.flow()))throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
   var flow=flows.flow(session,false);if(flow.protocol()!=GoogleFlowStore.Protocol.GIS||!flow.id().equals(id)||!"login".equals(flow.purpose()))throw new ApiException(ErrorCode.INVALID_CREDENTIALS);return challenge;}catch(IllegalStateException expired){throw new ApiException(ErrorCode.INVALID_CREDENTIALS);}}
 }
 public void consume(HttpSession session,Challenge challenge){
  synchronized(session){if(current(session,challenge.flow().id())!=challenge)throw new ApiException(ErrorCode.INVALID_CREDENTIALS);flows.flow(session,true);session.removeAttribute(KEY);}
 }
 public void cancel(HttpSession session,String id){
  if(session==null)return;
  synchronized(session){try{Object value=session.getAttribute(KEY);if(value instanceof Challenge challenge&&challenge.flow().id().equals(id)){
   if(flows.current(session,challenge.flow()))flows.clear(session);session.removeAttribute(KEY);}}catch(IllegalStateException expired){/* An expired session has no pending authentication to cancel. */}}
 }
}
