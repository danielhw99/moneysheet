package com.danielhw99.demo;

import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.common.api.ApiId;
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
    public record DemoInfo(ApiId userId, String email, boolean changesAllowed, long revision) { }

    private final DemoAdminService service;

    public DemoAdminController(DemoAdminService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<DemoInfo> read(HttpServletRequest request, @AuthenticationPrincipal AuthPrincipal actor) {
        return response(service.read(request, actor));
    }

    @PutMapping
    public ResponseEntity<DemoInfo> update(HttpServletRequest request, @AuthenticationPrincipal AuthPrincipal actor,
                                         @Valid @RequestBody DemoUpdate input) {
        return response(service.update(request, actor, input.expectedUserId().value(),
                input.revision(), input.changesAllowed()));
    }

    public record DemoReset(@NotNull ApiId expectedUserId, @NotNull @Positive Long revision) { }

    @PostMapping("/reset")
    public ResponseEntity<DemoInfo> reset(HttpServletRequest request, @AuthenticationPrincipal AuthPrincipal actor,
                                         @Valid @RequestBody DemoReset input) {
        return response(service.reset(request, actor, input.expectedUserId().value(), input.revision()));
    }

    private ResponseEntity<DemoInfo> response(DemoAccountRepository.State state) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                new DemoInfo(new ApiId(state.userId()), state.email(), state.changesAllowed(), state.revision()));
    }
}
