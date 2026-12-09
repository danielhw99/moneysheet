package com.danielhw99.banner;

import static org.assertj.core.api.Assertions.assertThat;
import com.danielhw99.banner.api.BannerDtos;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import org.junit.jupiter.api.Test;

class BannerSchemaTest {
    @Test void bannerInputSchemaDoesNotCollideWithBalanceInput() {
        var schema=ModelConverters.getInstance().resolveAsResolvedSchema(new AnnotatedType(BannerDtos.Input.class));
        assertThat(schema.schema.getName()).isEqualTo("BannerInput");
        assertThat(schema.schema.getProperties()).containsKeys("title","target","placements").doesNotContainKey("actualBalance");
    }
}
