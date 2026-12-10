package com.danielhw99.banner.security;

import com.danielhw99.auth.security.SecurityErrorWriter;
import com.danielhw99.common.error.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

public class BannerReadRateLimitFilter extends OncePerRequestFilter {
    private static final RequestMatcher LIST=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET,"/api/v1/banners");
    private static final RequestMatcher IMAGE=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET,"/api/v1/banners/*/image");
    private static final RequestMatcher HEAD_LIST=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.HEAD,"/api/v1/banners");
    private static final RequestMatcher HEAD_IMAGE=PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.HEAD,"/api/v1/banners/*/image");
    private final BannerReadLimiter limiter=new BannerReadLimiter();
    private final Clock clock;
    private final SecurityErrorWriter errors;
    public BannerReadRateLimitFilter(Clock clock,SecurityErrorWriter errors) {this.clock=clock;this.errors=errors;}
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        if(LIST.matches(request) || IMAGE.matches(request) || HEAD_LIST.matches(request) || HEAD_IMAGE.matches(request)) {
            try {limiter.request(request.getRemoteAddr(),clock.instant());}
            catch(ApiException limited) {
                response.setHeader("Retry-After",limited.getRetryAfterSeconds().toString());
                errors.write(request,response,limited.getErrorCode());return;
            }
        }
        chain.doFilter(request,response);
    }
}
