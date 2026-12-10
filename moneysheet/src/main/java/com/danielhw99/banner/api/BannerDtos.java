package com.danielhw99.banner.api;

import com.danielhw99.common.api.ApiId;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

public final class BannerDtos {
    public static final String DEFAULT_BACKGROUND_COLOR = "#fff4df";
    private BannerDtos() {}
    public record Target(@NotBlank String type, String screen, String version, String url) {}
    @Schema(name="BannerInput")
    public record Input(@NotBlank @Size(max=80) String title, @NotNull @Size(max=300) String description,
            @NotBlank @Size(max=200) String imageAlt, @NotBlank String kind,
            @NotNull @Size(min=1,max=2) List<@NotNull String> placements,
            @NotNull @Min(0) @Max(999) Integer displayOrder, OffsetDateTime startsAt, OffsetDateTime endsAt,
            @NotNull @Valid Target target, String backgroundColor) {
        public Input(String title,String description,String imageAlt,String kind,List<String> placements,Integer displayOrder,
                OffsetDateTime startsAt,OffsetDateTime endsAt,Target target) {
            this(title,description,imageAlt,kind,placements,displayOrder,startsAt,endsAt,target,null);
        }
    }
    public record Update(@NotNull @Min(1) Long version, @NotNull Boolean enabled,
            @NotBlank @Size(max=80) String title, @NotNull @Size(max=300) String description,
            @NotBlank @Size(max=200) String imageAlt, @NotBlank String kind,
            @NotNull @Size(min=1,max=2) List<@NotNull String> placements,
            @NotNull @Min(0) @Max(999) Integer displayOrder, OffsetDateTime startsAt, OffsetDateTime endsAt,
            @NotNull @Valid Target target, String backgroundColor) {
        public Update(Long version,Boolean enabled,String title,String description,String imageAlt,String kind,List<String> placements,
                Integer displayOrder,OffsetDateTime startsAt,OffsetDateTime endsAt,Target target) {
            this(version,enabled,title,description,imageAlt,kind,placements,displayOrder,startsAt,endsAt,target,null);
        }
        public Input input() { return new Input(title,description,imageAlt,kind,placements,displayOrder,startsAt,endsAt,target,backgroundColor); }
    }
    public record Visibility(@NotNull @Min(1) Long version, @NotNull Boolean enabled) {}
    public record Image(ApiId id, String url, String mime, int byteLength, int width, int height, String checksum) {}
    public record Detail(ApiId id, long version, String title, String description, String imageAlt, String kind,
            List<String> placements, int displayOrder, boolean enabled, Instant startsAt, Instant endsAt,
            Target target, Image image, String status, Instant createdAt, Instant updatedAt, String backgroundColor) {}
    public record PublicBanner(ApiId id, String title, String description, String imageAlt, String kind,
            String imageUrl, String imageVersion, Target target, String backgroundColor) {}
    public record PublicList(List<PublicBanner> items, Instant nextChangeAt) {}
    public record Page<T>(List<T> items, String nextCursor) {}
    public record Change(ApiId id, String action, Long version, String snapshot, Instant createdAt) {}
    public record AdminMe(ApiId userId, String nickname, List<String> permissions, List<String> imageFormats,
            long maxUploadBytes, int maxImageDimension, int maxImagePixels, int normalizedMaxDimension,
            long maxNormalizedBytes, List<String> allowedExternalHosts) {}
}
