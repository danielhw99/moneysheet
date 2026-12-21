package com.danielhw99.auth.reset;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth/password-resets")
public class PasswordResetController {
 private final PasswordResetService service;
 public PasswordResetController(PasswordResetService service){this.service=service;}
 @PostMapping
 @Operation(operationId="requestPasswordReset",summary="비밀번호 복구 요청",description="CSRF 필수. 주소 앞뒤 공백 제거·소문자 정규화. 계정 존재·Google 전용·메일 장애와 무관하게 같은 형태의 200 응답. 인증번호 6자리/10분, 재요청 60초·주소/IP당 시간당10회. Google 전용 계정과 미가입 주소에는 메일을 보내지 않으며 비밀번호를 만들지 않습니다. 본문으로 계정 존재나 실제 발송 성공을 알리지 않습니다.")
 public PasswordResetService.Sent request(@Valid @RequestBody PasswordResetInputs.Request input,HttpServletResponse response){response.setHeader("Cache-Control","no-store");return service.request(input.email());}
 @PostMapping("/confirmations")
 @Operation(operationId="confirmPasswordReset",summary="비밀번호 복구 인증번호 확인",description="CSRF 필수. 이메일·challengeId·6자리 번호, 오답5회. 성공마다 별도 일회용 verificationToken을 발급하고 이전 증명은 폐기합니다. 만료는 발송 시점부터10분이며 확인으로 연장되지 않습니다. 가입/이메일 변경 증명과 호환되지 않습니다.")
 public PasswordResetService.Verified confirm(@Valid @RequestBody PasswordResetInputs.Confirmation input,HttpServletResponse response){response.setHeader("Cache-Control","no-store");return service.confirm(input.email(),input.challengeId(),input.code());}
 @PostMapping("/completion") @ResponseStatus(HttpStatus.NO_CONTENT)
 @Operation(operationId="completePasswordReset",summary="비밀번호 재설정 완료",description="CSRF 필수. 이메일·verificationToken·newPassword. 가입과 같은10~20 Unicode 문자 비밀번호 정책. 현재 계정·주소·세션 버전에 묶인 증명으로만 변경하고 모든 기기의 세션 및 로그인 유지를 무효화합니다. 자동 로그인하지 않습니다. 재사용·동시 중복은 거부합니다. 204 이후 새 비밀번호로 직접 로그인합니다.")
 public void reset(@Valid @RequestBody PasswordResetInputs.Reset input,HttpServletResponse response){response.setHeader("Cache-Control","no-store");service.reset(input.email(),input.verificationToken(),input.newPassword());}
}
