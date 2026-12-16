package com.danielhw99.auth.google;
import java.util.Map;
import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.dto.Profile;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.service.AccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
@RestController
public class GoogleController {
 private final GoogleProperties properties;private final GoogleAccountService accounts;private final GoogleFlowStore flows;
 private final AuthController authentication;private final AccountService users;private final BannerProperties banners;
 public GoogleController(GoogleProperties properties,GoogleAccountService accounts,GoogleFlowStore flows,AuthController authentication,AccountService users,BannerProperties banners){this.properties=properties;this.accounts=accounts;this.flows=flows;this.authentication=authentication;this.users=users;this.banners=banners;}
 public record Status(boolean enabled,String status,String email,boolean emailVerificationRequired,String name,boolean hasPhoto,String photoDataUrl,boolean identityEnabled,String resultId) { @Override public String toString(){return "GoogleStatus[REDACTED]";} }
 @GetMapping("/api/v1/auth/google/status")
 public Status status(HttpServletRequest request,HttpServletResponse response){
  response.setHeader("Cache-Control","no-store");var result=flows.result(request.getSession(false),false);
  var identity=result==null?null:result.identity();
  var profile=properties.enabled()&&result!=null&&"signup_required".equals(result.status())?identity:null;
  boolean hasPhoto=profile!=null&&profile.hasPhoto();
  return new Status(properties.enabled(),result==null?"idle":result.status(),identity==null?null:identity.email(),identity!=null&&!identity.authoritativeEmail(),
   profile==null?null:profile.name(),hasPhoto,hasPhoto?"data:image/jpeg;base64,"+java.util.Base64.getEncoder().encodeToString(profile.photo()):null,properties.enabled(),profile==null?null:result.id());
 }
 @PostMapping("/api/v1/auth/google/start")
 public Map<String,String> start(@Valid @RequestBody GoogleInputs.Start input,@AuthenticationPrincipal AuthPrincipal principal,HttpServletRequest request){
  requirePublic(request);
  if("login".equals(input.purpose())){if(principal!=null)throw new ApiException(ErrorCode.CONFLICT);}
  else {if(principal==null)throw new ApiException(ErrorCode.UNAUTHENTICATED);accounts.checkStart(principal,input.purpose(),input.currentPassword());}
  var session=request.getSession();synchronized(session){
  flows.begin(session,input.purpose(),principal==null?null:principal.userId(),principal==null?0:principal.sessionVersion(),"login".equals(input.purpose())&&input.rememberMe(),GoogleFlowStore.Protocol.OIDC,input.loginHint());
  return Map.of("authorizationUrl","/api/v1/auth/google/authorization/google"+(input.loginHint()==null?"":"?attempt="+flows.flow(session,false).id()));
  }
 }
 @PostMapping("/api/v1/auth/google/signup")
 public Profile signup(@Valid @RequestBody GoogleInputs.Signup input,HttpServletRequest request,HttpServletResponse response){
  requirePublic(request);var result=flows.result(request.getSession(false),false);
  if(result==null||!"signup_required".equals(result.status())||result.identity()==null)throw new ApiException(ErrorCode.UNAUTHENTICATED);
  // Serialize submissions within this browser session; retain pending identity after validation failures.
  synchronized(request.getSession()){
   if(flows.result(request.getSession(false),false)!=result||!result.id().equals(input.resultId()))throw new ApiException(ErrorCode.CONFLICT);
   var context=request.getSession().getAttribute(org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
   if(context instanceof org.springframework.security.core.context.SecurityContext stored&&stored.getAuthentication()!=null&&stored.getAuthentication().getPrincipal() instanceof AuthPrincipal)throw new ApiException(ErrorCode.CONFLICT);
   var principal=accounts.signup(result.identity(),input);flows.clear(request.getSession());
   return authentication.establishGoogle(principal,result.rememberMe(),request,response);
  }
 }
 @PostMapping("/api/v1/auth/google/cancel") @ResponseStatus(HttpStatus.NO_CONTENT)
 public void cancel(HttpServletRequest request){flows.clear(request.getSession(false));}
 @GetMapping("/api/v1/me/authentication-methods")
 public GoogleAccountService.Methods methods(@AuthenticationPrincipal AuthPrincipal principal,HttpServletResponse response){response.setHeader("Cache-Control","no-store");return accounts.methods(principal.userId());}
 @PostMapping("/api/v1/me/google-account/unlink") @ResponseStatus(HttpStatus.NO_CONTENT)
 public void unlink(@AuthenticationPrincipal AuthPrincipal principal,@Valid @RequestBody GoogleInputs.Password input,HttpServletRequest request,HttpServletResponse response){requirePublic(request);accounts.unlink(principal.userId(),input.currentPassword());authentication.logout(request,response);}
 @PostMapping("/api/v1/me/google-deletion") @ResponseStatus(HttpStatus.NO_CONTENT)
 public void delete(@AuthenticationPrincipal AuthPrincipal principal,HttpServletRequest request,HttpServletResponse response){
  requirePublic(request);var result=flows.result(request.getSession(false),true);
  if(result==null||!"reauthenticated".equals(result.status())||!principal.userId().equals(result.owner())||principal.sessionVersion()!=result.version())throw new ApiException(ErrorCode.UNAUTHENTICATED);
  accounts.reauthenticate(principal.userId(),principal.sessionVersion(),result.identity());users.deleteGoogleAccount(principal.userId(),principal.sessionVersion());authentication.logout(request,response);
 }
 private void requirePublic(HttpServletRequest request){if(!properties.enabled()||(banners.getAdminPort()!=0&&banners.getAdminPort()==request.getLocalPort()))throw new ApiException(ErrorCode.NOT_FOUND);}
}
