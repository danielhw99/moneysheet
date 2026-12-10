package com.danielhw99.banner.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.danielhw99.common.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class BannerReadLimiterTest {
    private final Instant start=Instant.parse("2026-12-10T00:00:00Z");
    @Test void globalBurstIsBoundedAndWindowExpires() {
        var limiter=new BannerReadLimiter();var now=Clock.fixed(start,ZoneOffset.UTC);
        for(int i=0;i<60;i++)limiter.request("client-"+i,now.instant());
        assertThatThrownBy(()->limiter.request("other",now.instant())).isInstanceOf(ApiException.class);
        limiter.request("other",start.plusSeconds(1));
    }
    @Test void clientWindowCannotBeBypassedByWaitingForGlobalWindow() {
        var limiter=new BannerReadLimiter();
        for(int i=0;i<120;i++)limiter.request("client",start.plusSeconds(i/30));
        assertThatThrownBy(()->limiter.request("client",start.plusSeconds(5))).isInstanceOf(ApiException.class);
        limiter.request("client",start.plusSeconds(60));
    }
    @Test void fullClientTableRejectsNewKeysUntilExpired() {
        var limiter=new BannerReadLimiter(4096,120,120,60);
        // Fill within one minute, without crossing the global per-second cap.
        for(int i=0;i<4096;i++)limiter.request("client-"+i,start.plusNanos((i/60)*1_000_000_000L));
        assertThatThrownBy(()->limiter.request("new",start.plusSeconds(69))).isInstanceOf(ApiException.class);
        limiter.request("new",start.plusSeconds(121));
    }
}
