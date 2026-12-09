package com.danielhw99.banner.api;

import com.danielhw99.banner.service.BannerService;
import com.danielhw99.common.api.ApiId;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

@RestController
@RequestMapping("/api/v1/banners")
public class BannerController {
    private final BannerService service;
    public BannerController(BannerService service) {this.service=service;}
    @GetMapping
    @Operation(summary="활성 배너 조회",description="placement=home 또는 daily. 서버 시각 기준 게시·예약·종료와 정상 이미지를 검사합니다. 기능이 꺼져 있으면 빈 목록입니다.")
    public ResponseEntity<BannerDtos.PublicList> list(@RequestParam String placement) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.published(placement));
    }
    @GetMapping("/{id}/image")
    @Operation(summary="활성 배너 이미지",description="활성 여부와 파일 무결성을 검사한 뒤에만 ETag/304를 처리합니다. 비활성·예약 전·종료·삭제 이미지는 404입니다.")
    public ResponseEntity<byte[]> image(@PathVariable ApiId id,WebRequest request) {
        var image=service.image(id.value(),false);
        String etag="\""+image.checksum()+"\"";
        if(request.checkNotModified(etag)) return ResponseEntity.status(304).eTag(etag).cacheControl(CacheControl.noCache()).header("X-Content-Type-Options","nosniff").build();
        return ResponseEntity.ok().eTag(etag).cacheControl(CacheControl.noCache()).contentType(MediaType.parseMediaType(image.mime()))
                .header("X-Content-Type-Options","nosniff").body(image.bytes());
    }
}
