package com.danielhw99.user.email;
import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.google.GoogleFlowStore;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
@RestController @RequestMapping("/api/v1/me")
public class EmailChangeController {
 private final EmailChangeService service;
 private final GoogleFlowStore flows;
 private final AuthController authentication;
 public EmailChangeController(EmailChangeService service,GoogleFlowStore flows,AuthController authentication){this.service=service;this.flows=flows;this.authentication=authentication;}
 @PostMapping("/email-change/challenges") @Operation(summary="새 이메일 인증 요청",description="현재 비밀번호 또는 Google 전용 계정의 email_change 재인증 결과가 필요합니다.")
 public EmailChangeService.Sent request(@AuthenticationPrincipal AuthPrincipal principal,@Valid @RequestBody EmailChangeInputs.Request input,HttpServletRequest request,HttpServletResponse response){
  response.setHeader("Cache-Control","no-store");var session=request.getSession(false);if(session==null)throw new ApiException(ErrorCode.UNAUTHENTICATED);
  synchronized(session){
   var result=flows.result(session,false);
   boolean verified=result!=null&&"email_change_verified".equals(result.status())&&principal.userId().equals(result.owner())&&principal.sessionVersion()==result.version();
   var sent=service.request(principal,input.newEmail(),input.currentPassword(),verified?result.identity():null);
   if(verified)flows.result(session,true);return sent;
  }
 }
 @PostMapping("/email-change/confirmations") @Operation(summary="새 이메일 인증번호 확인",description="사용자·기존 주소·새 주소·세션 버전에 묶인 일회용 증명을 반환합니다. 가입용 증명과 호환되지 않습니다.")
 public EmailChangeService.Verified confirm(@AuthenticationPrincipal AuthPrincipal principal,@Valid @RequestBody EmailChangeInputs.Confirmation input,HttpServletResponse response){response.setHeader("Cache-Control","no-store");return service.confirm(principal,input.challengeId(),input.code());}
 @PutMapping("/email") @ResponseStatus(HttpStatus.NO_CONTENT) @Operation(summary="이메일 변경",description="새 이메일 인증 후 주소를 변경하고 모든 기기에서 로그아웃합니다. 사용자 ID·업무 기록·Google 연결은 유지하며 자동 재로그인하지 않습니다.")
 public void change(@AuthenticationPrincipal AuthPrincipal principal,@Valid @RequestBody EmailChangeInputs.Change input,HttpServletRequest request,HttpServletResponse response){response.setHeader("Cache-Control","no-store");service.change(principal,input.newEmail(),input.verificationToken());authentication.logout(request,response);}
}
