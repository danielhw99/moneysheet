package com.danielhw99.banner.api;

import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.banner.security.BannerAdminAccess;
import com.danielhw99.banner.service.BannerService;
import com.danielhw99.common.api.ApiId;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/admin")
public class BannerAdminController {
    private final BannerAdminAccess access;
    private final BannerService service;
    private final BannerProperties properties;
    public BannerAdminController(BannerAdminAccess access,BannerService service,BannerProperties properties) {
        this.access=access;this.service=service;this.properties=properties;
    }
    @GetMapping("/me")
    @Operation(summary="관리자 권한·업로드 정책",description="내부 리스너의 직접 로그인 세션과 현재 활성 관리자 권한을 요구합니다. 자동 로그인 복원 세션은 허용하지 않습니다.")
    public ResponseEntity<BannerDtos.AdminMe> me(HttpServletRequest request,@AuthenticationPrincipal AuthPrincipal user) {
        access.require(request,user);
        return ok(new BannerDtos.AdminMe(new ApiId(user.userId()),user.nickname(),
                access.managesDemo(request,user) ? List.of("banners:read","banners:write","demo:manage")
                        : List.of("banners:read","banners:write"),
                List.of("image/jpeg","image/png"),5L*1024*1024,8192,24_000_000,2048,2L*1024*1024,properties.getAllowedExternalHosts()));
    }
    @GetMapping("/banners")
    @Operation(summary="관리 배너 목록",description="ID 내림차순 커서 페이지. limit 기본20/최대100. 삭제된 항목은 includeArchived=true로 조회합니다.")
    public ResponseEntity<BannerDtos.Page<BannerDtos.Detail>> list(HttpServletRequest request,@AuthenticationPrincipal AuthPrincipal user,
            @RequestParam(required=false) ApiId cursor,@RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="false") boolean includeArchived) {
        access.require(request,user);return ok(service.page(cursor==null?null:cursor.value(),limit,includeArchived));
    }
    @GetMapping("/banners/{id}")
    @Operation(summary="관리 배너 상세")
    public ResponseEntity<BannerDtos.Detail> read(HttpServletRequest request,@AuthenticationPrincipal AuthPrincipal user,@PathVariable ApiId id) {
        access.require(request,user);return ok(service.read(id.value()));
    }
    @PostMapping(value="/banners",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary="비활성 배너 초안 생성",description="data는 application/json, file은 선택 JPEG/PNG입니다. enabled/version/ID는 입력하지 않습니다. Idempotency-Key는 UUID이며 JSON과 파일 내용이 같은 재요청에 기존 ID를 반환합니다.")
    public ResponseEntity<BannerDtos.Detail> create(HttpServletRequest request,@AuthenticationPrincipal AuthPrincipal user,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestPart("data") BannerDtos.Input data,
            @RequestPart(value="file",required=false) MultipartFile file) {
        access.require(request,user);var result=service.create(user.userId(),key,data,file);
        return ResponseEntity.created(URI.create("/api/v1/admin/banners/"+result.id().value())).cacheControl(CacheControl.noStore()).body(result);
    }
    @PutMapping(value="/banners/{id}",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary="배너 묶음 저장",description="data에 최신 version과 편집 가능한 전체 필드(enabled 포함)를 보냅니다. file 생략 시 유지. 문구·이미지·설정·감사 이력은 함께 반영되며 버전 충돌은409입니다.")
    public ResponseEntity<BannerDtos.Detail> save(HttpServletRequest request,@AuthenticationPrincipal AuthPrincipal user,@PathVariable ApiId id,
            @Valid @RequestPart("data") BannerDtos.Update data,@RequestPart(value="file",required=false) MultipartFile file) {
        access.require(request,user);return ok(service.save(user.userId(),id.value(),data,file));
    }
    @PatchMapping("/banners/{id}/visibility")
    @Operation(summary="저장된 배너 게시·중단",description="{version,enabled}. 게시는 정상 이미지·기간·이동 대상과 위치별 동시 게시10개 제한을 다시 검사합니다.")
    public ResponseEntity<BannerDtos.Detail> visibility(HttpServletRequest request,@AuthenticationPrincipal AuthPrincipal user,@PathVariable ApiId id,
            @Valid @RequestBody BannerDtos.Visibility data) {
        access.require(request,user);return ok(service.visibility(user.userId(),id.value(),data));
    }
    @GetMapping("/banners/{id}/image")
    @Operation(summary="관리자 이미지 미리보기",description="초안·비활성 이미지를 포함합니다. 원본 파일 경로나 이름을 공개하지 않습니다.")
    public ResponseEntity<byte[]> image(HttpServletRequest request,@AuthenticationPrincipal AuthPrincipal user,@PathVariable ApiId id) {
        access.require(request,user);var result=service.image(id.value(),true);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(result.mime()))
                .header("X-Content-Type-Options","nosniff").body(result.bytes());
    }
    @DeleteMapping("/banners/{id}")
    @Operation(summary="배너 논리 삭제",description="version 필수. 즉시 비노출이며 기존 이미지·감사 이력은 물리 삭제하지 않습니다. 재삭제와 일반 상세 재조회는404입니다.")
    public ResponseEntity<Void> delete(HttpServletRequest request,@AuthenticationPrincipal AuthPrincipal user,@PathVariable ApiId id,@RequestParam @Min(1) long version) {
        access.require(request,user);service.archive(user.userId(),id.value(),version);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    @GetMapping("/banners/{id}/changes")
    @Operation(summary="배너 변경 이력",description="삭제된 배너의 이력도 조회합니다. 최신 ID 내림차순, limit 기본20/최대100입니다.")
    public ResponseEntity<BannerDtos.Page<BannerDtos.Change>> changes(HttpServletRequest request,@AuthenticationPrincipal AuthPrincipal user,@PathVariable ApiId id,
            @RequestParam(required=false) ApiId cursor,@RequestParam(defaultValue="20") int limit) {
        access.require(request,user);return ok(service.changes(id.value(),cursor==null?null:cursor.value(),limit));
    }
    private <T> ResponseEntity<T> ok(T value) {return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);}
}
