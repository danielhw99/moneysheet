package com.danielhw99.banner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.danielhw99.banner.api.BannerDtos.Input;
import com.danielhw99.banner.api.BannerDtos.Target;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.banner.service.BannerPolicy;
import com.danielhw99.common.error.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BannerAppearanceTest {
    private final BannerProperties properties = new BannerProperties();
    private final BannerPolicy policy = new BannerPolicy(properties);
    private final JsonMapper mapper = JsonMapper.builder().build();
    private Input input() {return new Input("t","","a","announcement",List.of("home"),0,null,null,new Target("install",null,null,null));}
    @Test void omittedColorKeepsExistingCream() {
        assertThat(mapper.writeValueAsString(policy.validate(input()))).contains("\"backgroundColor\":\"#fff4df\"");
    }
    @Test void colorIsValidatedAndCanonicalized() {
        String base=mapper.writeValueAsString(input()).replace(",\"backgroundColor\":null", "");
        Input colored=mapper.readValue(base.substring(0,base.length()-1)+",\"backgroundColor\":\"#AABBCC\"}",Input.class);
        assertThat(mapper.writeValueAsString(policy.validate(colored))).contains("\"backgroundColor\":\"#aabbcc\"");
    }
    @Test void unsafeColorsAreRejected() {
        for(String color:List.of("red","#fff","#123456;display:none","#12345678"," #123456")) {
            var i=input();
            assertThatThrownBy(()->policy.validate(new Input(i.title(),i.description(),i.imageAlt(),i.kind(),i.placements(),i.displayOrder(),null,null,i.target(),color)))
                    .isInstanceOf(ApiException.class);
        }
    }
    @Test void advertisementsStillRequireExternalTarget() {
        var i=input();
        assertThatThrownBy(()->policy.validate(new Input(i.title(),i.description(),i.imageAlt(),"advertisement",i.placements(),i.displayOrder(),null,null,i.target())))
                .isInstanceOf(ApiException.class);
    }
    @Test void announcementsCanLinkOnlyToApprovedHttpsHosts() {
        properties.setAllowedExternalHosts(List.of("moneysheet.site"));
        Input link=new Input("t","","a","announcement",List.of("home"),0,null,null,new Target("external",null,null,"https://moneysheet.site/privacy/"));
        assertThat(policy.validate(link).target().url()).isEqualTo("https://moneysheet.site/privacy/");
        Input bad=new Input("t","","a","announcement",List.of("home"),0,null,null,new Target("external",null,null,"https://moneysheet.site.evil.test/"));
        assertThatThrownBy(()->policy.validate(bad)).isInstanceOf(ApiException.class);
    }
}
