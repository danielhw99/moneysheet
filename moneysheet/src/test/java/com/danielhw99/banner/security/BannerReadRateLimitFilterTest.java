package com.danielhw99.banner.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import com.danielhw99.auth.security.SecurityErrorWriter;
import com.danielhw99.common.error.ErrorCode;
import jakarta.servlet.FilterChain;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class BannerReadRateLimitFilterTest {
    @Test void blocksPublicBannerReadsButLeavesFinancialAdminAndWritesAlone() throws Exception {
        var errors=mock(SecurityErrorWriter.class);var chain=mock(FilterChain.class);
        var filter=new BannerReadRateLimitFilter(Clock.fixed(Instant.parse("2026-12-10T00:00:00Z"),ZoneOffset.UTC),errors);
        for(int i=0;i<60;i++)filter.doFilter(new MockHttpServletRequest("GET","/api/v1/banners"),new MockHttpServletResponse(),chain);
        var response=new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET","/api/v1/banners/1/image"),response,chain);
        assertThat(response.getHeader("Retry-After")).isEqualTo("1");
        verify(errors).write(any(),eq(response),eq(ErrorCode.RATE_LIMITED));
        var head=new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("HEAD","/api/v1/banners"),head,chain);
        assertThat(head.getHeader("Retry-After")).isEqualTo("1");
        verify(errors).write(any(),eq(head),eq(ErrorCode.RATE_LIMITED));
        filter.doFilter(new MockHttpServletRequest("GET","/api/v1/records"),new MockHttpServletResponse(),chain);
        filter.doFilter(new MockHttpServletRequest("GET","/api/v1/admin/banners"),new MockHttpServletResponse(),chain);
        filter.doFilter(new MockHttpServletRequest("POST","/api/v1/banners"),new MockHttpServletResponse(),chain);
        verify(chain,times(63)).doFilter(any(),any());
    }
}
