package com.danielhw99.auth.controller;

import com.danielhw99.auth.dto.CsrfResponse;
import com.danielhw99.auth.dto.Profile;
import com.danielhw99.auth.dto.SignupInput;
import com.danielhw99.auth.dto.LoginInput;
import com.danielhw99.auth.service.LoginService;
import com.danielhw99.auth.security.SessionExpiryFilter;
import java.time.Clock;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import com.danielhw99.auth.service.SignupService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final com.danielhw99.auth.remember.RememberLoginService remember;
    private final com.danielhw99.auth.remember.RememberCookies rememberCookies;
    private final SignupService signup;
    private final LoginService login;
    private final HttpSessionSecurityContextRepository contexts;
    private final HttpSessionCsrfTokenRepository csrfTokens;
    private final Clock clock;
    private final boolean secureCookie;
    public AuthController(SignupService signup, LoginService login, HttpSessionSecurityContextRepository contexts,
            HttpSessionCsrfTokenRepository csrfTokens, Clock clock,
            @Value("${server.servlet.session.cookie.secure:true}") boolean secureCookie,com.danielhw99.auth.remember.RememberLoginService remember,com.danielhw99.auth.remember.RememberCookies rememberCookies) {
        this.remember=remember;this.rememberCookies=rememberCookies;
        this.signup=signup;this.login=login;this.contexts=contexts;
        this.csrfTokens=csrfTokens;this.clock=clock;this.secureCookie=secureCookie;
    }

    @GetMapping("/csrf")
    @Operation(summary="CSRF 토큰 취득", description="가입 및 로그인 전 취득하고 로그인·로그아웃 후 다시 취득합니다.")
    public CsrfResponse csrf(@Parameter(hidden = true) CsrfToken token) { return new CsrfResponse(token.getToken(), token.getHeaderName()); }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary="회원가입", description="동일 이메일의 인증 성공 증명 verificationToken이 필수이며 한 번만 소비합니다. 성공 후 기존 비밀번호 로그인 경로로 세션을 생성합니다. 응답은 201 Profile이며 세션 ID가 교체되고 기존 CSRF는 폐기되므로 다시 취득해야 합니다. 가입 성공 시 로그인 유지 증명도 발급합니다. 가입 DB 커밋 이후 로그인 단계가 실패할 수 있으며 이때는 재가입 대신 기존 이메일 로그인으로 복구합니다. 이용약관 termsVersion과 개인정보처리방침 privacyPolicyVersion은 각각 2026-12-01입니다. termsAgreed, privacyAgreed, ageConfirmed는 모두 true여야 합니다. ageConfirmed는 만 14세 이상이라는 자기 확인이며 나이 인증이나 생년월일 수집이 아닙니다. 필수 확인 누락/거짓값 또는 문서 버전 불일치는 400 VALIDATION과 해당 필드 오류로 거부되며 인증 증명을 소비하지 않습니다.")
    public Profile signup(@Valid @RequestBody SignupInput input, HttpServletRequest request, HttpServletResponse response) {
        signup.signup(input);
        // Reuse password verification, owner/version locking, cookie cleanup and session establishment.
        return login(new LoginInput(input.email(), input.password(), true), request, response);
    }

    @PostMapping("/login")
    @Operation(summary="로그인", description="rememberMe 생략은 false입니다. true면 30일 로그인 유지 증명을 발급합니다. 세션 ID 교체 후 CSRF를 다시 취득해야 합니다.")
    public Profile login(@Valid @RequestBody LoginInput input, HttpServletRequest request,HttpServletResponse response) {
        var grant=remember.login(login.authenticate(input),input.rememberMe(),rememberCookies.read(request));
        return establish(grant,request,response);
    }

    @PostMapping("/session")
    @Operation(summary="로그인 유지 세션 복원",description="본문 없이 MS_REMEMBER 쿠키와 CSRF로 복원합니다. entry=true는 앱 진입으로 검증한 증명의 만료를 현재+30일로 갱신합니다. 생략/false는 기간을 연장하지 않습니다. 성공 시 증명 교체, 직전 증명10초 내 중복409, 만료·무효401. 성공 후 CSRF 재취득. 실패401/409는 유지 쿠키를 삭제하지 않습니다.")
    public Profile restore(@org.springframework.web.bind.annotation.RequestParam(defaultValue="false") boolean entry,HttpServletRequest request,HttpServletResponse response) throws java.io.IOException {
        if(request.getInputStream().read()!=-1)throw new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.VALIDATION);
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if(auth!=null && auth.getPrincipal() instanceof com.danielhw99.auth.security.AuthPrincipal principal){
            if(!entry)return remember.current(principal).profile();
            var grant=remember.enter(principal,rememberCookies.read(request));
            if(grant.cookieValue()!=null)rememberCookies.write(response,grant);
            return grant.principal().profile();
        }
        return establish(entry?remember.restore(rememberCookies.read(request),true):remember.restore(rememberCookies.read(request)),request,response);
    }

    public static final String AUTHENTICATION_METHOD = AuthController.class.getName()+".method";
    public Profile establishGoogle(com.danielhw99.auth.security.AuthPrincipal principal,boolean rememberMe,HttpServletRequest request,HttpServletResponse response) {
        synchronized(request.getSession()){
        var result=establish(remember.login(principal,rememberMe,rememberCookies.read(request)),request,response);
        request.getSession().setAttribute(AUTHENTICATION_METHOD,"google");return result;}
    }
    private Profile establish(com.danielhw99.auth.remember.RememberGrant grant,HttpServletRequest request,HttpServletResponse response) {
        var principal=grant.principal();
        var session=request.getSession();
        synchronized(session){
        var stored=session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        if(stored instanceof org.springframework.security.core.context.SecurityContext previous
                && previous.getAuthentication()!=null
                && previous.getAuthentication().getPrincipal() instanceof com.danielhw99.auth.security.AuthPrincipal existing
                && !existing.userId().equals(principal.userId()))
            throw new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.CONFLICT);
        request.changeSessionId();
        session.setAttribute(AUTHENTICATION_METHOD,"password");
        csrfTokens.saveToken(null,request,response);
        session.setAttribute(SessionExpiryFilter.LOGIN_AT,clock.instant());
        session.setAttribute(SessionExpiryFilter.LAST_SEEN,clock.instant());
        var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal,null,List.of()));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context,request,response);
        rememberCookies.write(response,grant);
        return principal.profile();
        }
    }

    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary="모든 기기 로그아웃", description="인증된 세션과 CSRF가 필요하며 요청 본문은 없습니다. 사용자 세션 버전을 증가시키고 모든 로그인 유지 증명을 폐기합니다. 성공 204 후 현재 세션과 쿠키도 정리하며 자동 재로그인하지 않습니다. 다른 기기는 다음 요청에서 401을 받습니다. 업무 기록과 Google 연결은 보존합니다.")
    public void logoutAll(HttpServletRequest request,HttpServletResponse response) throws java.io.IOException {
        if(request.getContentLengthLong()>0 || request.getInputStream().read()!=-1)throw new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.VALIDATION);
        logoutAllFor(request,response,null);
    }

    @PostMapping("/logout-all-confirmed")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary="확인한 계정의 모든 기기 로그아웃",description="CSRF와 인증이 필요하며 expectedUserId가 현재 세션 계정과 일치할 때만 모든 세션을 폐기합니다. 불일치는 409로 거부합니다.")
    public void logoutAllConfirmed(@Valid @RequestBody com.danielhw99.auth.dto.ConfirmedLogoutInput input,HttpServletRequest request,HttpServletResponse response){
        logoutAllFor(request,response,input.expectedUserId().value());
    }

    private void logoutAllFor(HttpServletRequest request,HttpServletResponse response,Long expectedUserId){
        var session=request.getSession(false);
        if(session==null)throw new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.UNAUTHENTICATED);
        synchronized(session){
            var authentication=SecurityContextHolder.getContext().getAuthentication();
            var principal=authentication!=null&&authentication.getPrincipal() instanceof com.danielhw99.auth.security.AuthPrincipal value?value:null;
            if(principal==null)throw new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.UNAUTHENTICATED);
            if(expectedUserId!=null&&!expectedUserId.equals(principal.userId()))throw new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.CONFLICT);
            remember.logoutAll(principal);
            endCurrentSession(request,response);
        }
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary="로그아웃", description="현재 브라우저의 세션·로그인 유지 증명을 폐기합니다. 세션 만료 후에도 CSRF를 취득해 호출할 수 있습니다.")
    public void logout(HttpServletRequest request,HttpServletResponse response) {
        var authentication=SecurityContextHolder.getContext().getAuthentication();
        var principal=authentication!=null&&authentication.getPrincipal() instanceof com.danielhw99.auth.security.AuthPrincipal value?value:null;
        remember.logout(principal,rememberCookies.read(request));
        endCurrentSession(request,response);
    }

    private void endCurrentSession(HttpServletRequest request,HttpServletResponse response) {
        rememberCookies.write(response,new com.danielhw99.auth.remember.RememberGrant(null,null,null));
        var logout = new SecurityContextLogoutHandler();
        // Other in-flight requests may hold the session context; retain their principal for version checks.
        logout.setClearAuthentication(false);
        logout.logout(request,response,SecurityContextHolder.getContext().getAuthentication());
        response.addHeader(HttpHeaders.SET_COOKIE,ResponseCookie.from("JSESSIONID", "").path("/")
                .httpOnly(true).secure(secureCookie).sameSite("Lax").maxAge(0).build().toString());
    }
}
