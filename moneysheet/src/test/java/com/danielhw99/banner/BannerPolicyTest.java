package com.danielhw99.banner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.danielhw99.banner.api.BannerDtos.Input;
import com.danielhw99.banner.api.BannerDtos.Target;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.banner.service.BannerPolicy;
import com.danielhw99.common.error.ApiException;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class BannerPolicyTest {
    private final BannerProperties properties = new BannerProperties();
    private final BannerPolicy policy = new BannerPolicy(properties);
    private Input input(Target target) {
        return new Input(" 소개 ", "", "배너", "announcement", List.of("home", "daily"), 0,
                null, null, target);
    }
    @Test void internalTargetsAndPlacementAreStrict() {
        assertThat(policy.validate(input(new Target("screen", "displaySettings", null, null))).title()).isEqualTo("소개");
        assertThatThrownBy(() -> policy.validate(input(new Target("screen", "admin", null, null)))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> policy.validate(input(new Target("install", null, "1.0.0", null)))).isInstanceOf(ApiException.class);
        var duplicate = new Input("t", "", "a", "announcement", List.of("home", "home"), 0, null, null, new Target("install", null, null, null));
        assertThatThrownBy(() -> policy.validate(duplicate)).isInstanceOf(ApiException.class);
    }
    @Test void externalLinksRequireExactApprovedHttpsHost() {
        properties.setAllowedExternalHosts(List.of("example.com"));
        for (String url : List.of("http://example.com", "https://example.com.evil.test", "https://user@example.com", "https://example.com:8443", "https://127.0.0.1")) {
            assertThatThrownBy(() -> policy.validate(ad(url))).isInstanceOf(ApiException.class);
        }
        assertThat(policy.validate(ad("https://example.com/offer?q=1")).target().url()).isEqualTo("https://example.com/offer?q=1");
    }
    @Test void schedulesAreClosedOpenAndRequirePositivePeriod() {
        var start = OffsetDateTime.parse("2026-12-09T10:00:00+09:00");
        assertThatThrownBy(() -> policy.validate(new Input("t", "", "a", "announcement", List.of("home"), 0, start, start,
                new Target("install", null, null, null)))).isInstanceOf(ApiException.class);
    }
    @Test void releaseVersionMustFitPersistedTargetLengthBeforeMatching() {
        assertThat(policy.validate(input(new Target("releaseNotes",null,"1.2.3",null))).target().version()).isEqualTo("1.2.3");
        assertThatThrownBy(()->policy.validate(input(new Target("releaseNotes",null,"1".repeat(2045)+".2.3",null))))
                .isInstanceOf(ApiException.class);
    }
    private Input ad(String url) {
        return new Input("ad", "", "ad", "advertisement", List.of("home"), 0, null, null, new Target("external", null, null, url));
    }
}
