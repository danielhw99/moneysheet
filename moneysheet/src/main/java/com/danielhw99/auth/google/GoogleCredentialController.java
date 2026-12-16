package com.danielhw99.auth.google;

import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name="moneysheet.google.enabled",havingValue="true")
public class GoogleCredentialController {
 private final GoogleCredentialAttempts attempts;private final GoogleCredentialVerifier verifier;private final GoogleProperties properties;
 private final GoogleFlowStore flows;private final GoogleAccountService accounts;private final AuthController authentication;
 private final GoogleProfileImageService images;private final BannerProperties banners;private final AuthRateLimiter limiter;
 public GoogleCredentialController(GoogleCredentialAttempts attempts,GoogleCredentialVerifier verifier,GoogleProperties properties,GoogleFlowStore flows,GoogleAccountService accounts,AuthController authentication,GoogleProfileImageService images,BannerProperties banners,AuthRateLimiter limiter){
  this.attempts=attempts;this.verifier=verifier;this.properties=properties;this.flows=flows;this.accounts=accounts;this.authentication=authentication;this.images=images;this.banners=banners;this.limiter=limiter;
 }
 public record Start(boolean rememberMe) { }
 public record Started(String clientId,String attemptId,String nonce){@Override public String toString(){return "Started[REDACTED]";}}
 public record Credential(@NotBlank @Size(max=64) String attemptId,@NotBlank @Size(max=16384) String credential){@Override public String toString(){return "Credential[REDACTED]";}}
 public record Cancel(@NotBlank @Size(max=64) String attemptId) { }
 @PostMapping("/api/v1/auth/google/identity/start")
 public Started start(@Valid @RequestBody Start input,@AuthenticationPrincipal AuthPrincipal principal,HttpServletRequest request,HttpServletResponse response){
  requireLogin(request,principal);limiter.request(request.getRemoteAddr(),false);response.setHeader("Cache-Control","no-store");
  var value=attempts.begin(request.getSession(),input.rememberMe());return new Started(properties.clientId(),value.flow().id(),value.nonce());
 }
 @PostMapping("/api/v1/auth/google/identity/credential") @ResponseStatus(HttpStatus.NO_CONTENT)
 public void credential(@Valid @RequestBody Credential input,@AuthenticationPrincipal AuthPrincipal principal,HttpServletRequest request,HttpServletResponse response){
  requireLogin(request,principal);limiter.request(request.getRemoteAddr(),false);response.setHeader("Cache-Control","no-store");
  var session=request.getSession(false);var challenge=attempts.current(session,input.attemptId());var verified=verifier.verify(input.credential(),challenge.nonce());
  synchronized(session){
   requireLogin(request,principal);attempts.consume(session,challenge);
   var identity=verified.identity();var account=accounts.signIn(identity);
   if(account!=null){authentication.establishGoogle(account,challenge.flow().rememberMe(),request,response);flows.clear(request.getSession());}
   else{
    boolean existing=accounts.emailExists(identity.email());if(!existing)identity=identity.withPhoto(images.load(verified.picture()));
    flows.result(session,challenge.flow(),existing?"link_required":"signup_required",identity,null,0,challenge.flow().rememberMe());
   }
  }
 }
 @PostMapping("/api/v1/auth/google/identity/cancel") @ResponseStatus(HttpStatus.NO_CONTENT)
 public void cancel(@Valid @RequestBody Cancel input,HttpServletRequest request){
  requirePublic(request);attempts.cancel(request.getSession(false),input.attemptId());
 }
 private void requirePublic(HttpServletRequest request){if(!properties.enabled()||(banners.getAdminPort()!=0&&request.getLocalPort()==banners.getAdminPort()))throw new ApiException(ErrorCode.FORBIDDEN);}
 private void requireLogin(HttpServletRequest request,AuthPrincipal principal){
  requirePublic(request);var session=request.getSession(false);Object context=session==null?null:session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
  if(principal!=null||(context instanceof SecurityContext security&&security.getAuthentication()!=null&&security.getAuthentication().getPrincipal() instanceof AuthPrincipal))throw new ApiException(ErrorCode.CONFLICT);
 }
}
