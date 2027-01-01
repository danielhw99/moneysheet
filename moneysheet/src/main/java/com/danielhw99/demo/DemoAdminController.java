package com.danielhw99.demo;

import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.common.api.ApiId;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/demo-account")
public class DemoAdminController {
    public record DemoUpdate(@NotNull ApiId expectedUserId, @NotNull @Positive Long revision,
                             @NotNull Boolean changesAllowed) { }
    public record DemoInfo(ApiId userId, String email, boolean changesAllowed, long revision, boolean baselineSaved) { }

    private final DemoAdminService service;

    public DemoAdminController(DemoAdminService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary="시연 계정 조회", description="내부 포트에서 직접 로그인한 demo:manage 관리자 전용입니다. 미지정 시 404입니다.")
    public ResponseEntity<DemoInfo> read(HttpServletRequest request, @AuthenticationPrincipal AuthPrincipal actor) {
        return response(service.read(request, actor));
    }

    @PutMapping
    @Operation(summary="시연 계정 변경 허용 설정", description="조회한 대상 ID와 revision이 일치해야 합니다. 충돌 시 409로 응답합니다.")
    public ResponseEntity<DemoInfo> update(HttpServletRequest request, @AuthenticationPrincipal AuthPrincipal actor,
                                         @Valid @RequestBody DemoUpdate input) {
        return response(service.update(request, actor, input.expectedUserId().value(),
                input.revision(), input.changesAllowed()));
    }

    public record DemoReset(@NotNull ApiId expectedUserId, @NotNull @Positive Long revision) { }

    @PostMapping("/restore")
    @Operation(summary="시연 계정 기준 상태 복원", description="계정과 인증 정보는 유지하고 기준 상태로 금융 데이터를 복원합니다. 기준 상태가 없거나 revision이 오래되면 409입니다.")
    public ResponseEntity<DemoInfo> reset(HttpServletRequest request, @AuthenticationPrincipal AuthPrincipal actor,
                                         @Valid @RequestBody DemoReset input) {
        return response(service.reset(request, actor, input.expectedUserId().value(), input.revision()));
    }

    @PostMapping("/baseline")
    @Operation(summary="현재 시연 데이터를 기준 상태로 저장", description="기존 기준 상태를 교체합니다. 확인한 대상 ID와 revision이 필요합니다.")
    public ResponseEntity<DemoInfo> capture(HttpServletRequest request, @AuthenticationPrincipal AuthPrincipal actor,
                                           @Valid @RequestBody DemoReset input) {
        return response(service.capture(request, actor, input.expectedUserId().value(), input.revision()));
    }

    private ResponseEntity<DemoInfo> response(DemoAccountRepository.State state) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                new DemoInfo(new ApiId(state.userId()), state.email(), state.changesAllowed(), state.revision(), state.baselineSaved()));
    }
}
