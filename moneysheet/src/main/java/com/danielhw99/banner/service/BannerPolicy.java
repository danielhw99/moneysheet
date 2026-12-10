package com.danielhw99.banner.service;

import com.danielhw99.banner.api.BannerDtos.Input;
import com.danielhw99.banner.api.BannerDtos.Target;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class BannerPolicy {
    private final BannerProperties properties;
    public BannerPolicy(BannerProperties properties) { this.properties=properties; }
    public Input validate(Input input) {
        if(input==null) throw invalid("data");
        String title=text(input.title(),80,"title",false);
        String description=text(input.description(),300,"description",true);
        String alt=text(input.imageAlt(),200,"imageAlt",false);
        if(!Set.of("announcement","advertisement").contains(input.kind()==null?"":input.kind())) throw invalid("kind");
        if(input.placements()==null || input.placements().isEmpty() || input.placements().size()>2
                || input.placements().stream().anyMatch(p->!Set.of("home","daily").contains(p==null?"":p))
                || new HashSet<>(input.placements()).size()!=input.placements().size()) throw invalid("placements");
        if(input.displayOrder()==null || input.displayOrder()<0 || input.displayOrder()>999) throw invalid("displayOrder");
        var start=normalize(input.startsAt()); var end=normalize(input.endsAt());
        if(start!=null && end!=null && !start.isBefore(end)) throw invalid("endsAt");
        Target target=input.target();
        if(target==null || target.type()==null) throw invalid("target");
        boolean valid=switch(target.type()) {
            case "screen" -> "displaySettings".equals(target.screen()) && target.version()==null && target.url()==null;
            case "releaseNotes" -> target.screen()==null && target.url()==null && target.version()!=null
                    && target.version().length()<=2048
                    && target.version().matches("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)");
            case "install" -> target.screen()==null && target.version()==null && target.url()==null;
            case "external" -> target.screen()==null && target.version()==null && external(target.url());
            default -> false;
        };
        if(!valid || ("advertisement".equals(input.kind()) && !"external".equals(target.type()))) throw invalid("target");
        return new Input(title,description,alt,input.kind(),input.placements().stream().sorted().toList(),input.displayOrder(),start,end,target,color(input.backgroundColor()));
    }
    private String color(String value) {
        if(value==null) return com.danielhw99.banner.api.BannerDtos.DEFAULT_BACKGROUND_COLOR;
        if(!value.matches("#[0-9a-fA-F]{6}")) throw invalid("backgroundColor");
        return value.toLowerCase(Locale.ROOT);
    }
    private boolean external(String value) {
        if(value==null || value.length()>2048 || value.chars().anyMatch(Character::isWhitespace)) return false;
        try {
            URI uri=URI.create(value); String host=uri.getHost();
            return "https".equals(uri.getScheme()) && host!=null && uri.getRawUserInfo()==null
                    && (uri.getPort()==-1 || uri.getPort()==443) && !host.matches("[0-9.]+") && !host.contains(":")
                    && properties.getAllowedExternalHosts().stream().anyMatch(allowed->allowed.equals(host.toLowerCase(Locale.ROOT)));
        } catch(IllegalArgumentException invalid) { return false; }
    }
    public static boolean live(boolean enabled,Instant start,Instant end,Instant now) {
        return enabled && (start==null || !now.isBefore(start)) && (end==null || now.isBefore(end));
    }
    private OffsetDateTime normalize(OffsetDateTime value) {
        if(value==null) return null;
        var utc=value.withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
        if(utc.getYear()<1000 || utc.getYear()>9999) throw invalid("startsAt");
        return utc;
    }
    private String text(String value,int max,String field,boolean empty) {
        if(value==null || value.length()>max || (!empty && value.isBlank())) throw invalid(field);
        return value.strip();
    }
    public static ApiException invalid(String field) {
        return new ApiException(ErrorCode.VALIDATION,field,"배너 설정을 확인해 주세요.");
    }
}
