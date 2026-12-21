package com.danielhw99.auth.security;
import java.io.IOException;
import com.danielhw99.common.error.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
public class AuthRateLimitFilter extends OncePerRequestFilter {
    private static final RequestMatcher LOGIN = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST,"/api/v1/auth/login");
    private static final RequestMatcher RESTORE=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST,"/api/v1/auth/session");
    private static final RequestMatcher SIGNUP = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST,"/api/v1/auth/signup");
    private static final RequestMatcher GOOGLE_START=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST,"/api/v1/auth/google/start");
    private static final RequestMatcher GOOGLE_SIGNUP=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST,"/api/v1/auth/google/signup");
    private static final RequestMatcher GOOGLE_CALLBACK=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET,"/api/v1/auth/google/callback");
    private final AuthRateLimiter limiter;
    private static final RequestMatcher SEND = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST,"/api/v1/auth/email-verifications");
    private static final RequestMatcher CONFIRM = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST,"/api/v1/auth/email-verifications/confirmation");
    private static final RequestMatcher EMAIL_CHANGE_SEND=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST,"/api/v1/me/email-change/challenges");
    private static final RequestMatcher EMAIL_CHANGE_CONFIRM=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST,"/api/v1/me/email-change/confirmations");
    private static final RequestMatcher RESET_SEND=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST,"/api/v1/auth/password-resets");
    private static final RequestMatcher RESET_CONFIRM=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST,"/api/v1/auth/password-resets/confirmations");
    private static final RequestMatcher RESET_COMPLETE=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST,"/api/v1/auth/password-resets/completion");
    private final SecurityErrorWriter errors;
    public AuthRateLimitFilter(AuthRateLimiter limiter,SecurityErrorWriter errors) { this.limiter=limiter;this.errors=errors; }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)
            throws ServletException,IOException {
        boolean signup=SIGNUP.matches(request)||GOOGLE_SIGNUP.matches(request);
        boolean confirm=CONFIRM.matches(request)||EMAIL_CHANGE_CONFIRM.matches(request)||RESET_CONFIRM.matches(request)||RESET_COMPLETE.matches(request);
        boolean send=SEND.matches(request)||EMAIL_CHANGE_SEND.matches(request)||RESET_SEND.matches(request);
        if(RESTORE.matches(request) || signup || LOGIN.matches(request) || send || confirm || GOOGLE_START.matches(request) || GOOGLE_CALLBACK.matches(request)) {
            try {
                if(RESTORE.matches(request)) limiter.restoreRequest(request.getRemoteAddr());
                else if(send || confirm) limiter.verificationRequest(request.getRemoteAddr(),confirm);
                else limiter.request(request.getRemoteAddr(),signup);
            }
            catch(ApiException limited) {
                response.setHeader("Retry-After",limited.getRetryAfterSeconds().toString());
                errors.write(request,response,limited.getErrorCode());return;
            }
        }
        chain.doFilter(request,response);
    }
}
