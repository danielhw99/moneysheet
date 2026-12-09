package com.danielhw99.banner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.banner.repository.BannerRepository;
import com.danielhw99.banner.service.BannerService;
import java.time.Clock;
import org.junit.jupiter.api.Test;

class BannerDisabledTest {
    @Test void disabledPublicListDoesNotRequireMigratedBannerTablesOrVolume() {
        var repository=mock(BannerRepository.class);
        var service=new BannerService(repository,null,null,null,new BannerProperties(),null,null,Clock.systemUTC());
        assertThat(service.published("home").items()).isEmpty();
        assertThat(service.published("home").nextChangeAt()).isNull();
        verifyNoInteractions(repository);
    }
}
