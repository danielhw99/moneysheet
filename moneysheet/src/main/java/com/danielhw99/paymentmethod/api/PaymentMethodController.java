package com.danielhw99.paymentmethod.api;

import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.paymentmethod.service.PaymentMethodService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payment-methods")
public class PaymentMethodController {
    private final PaymentMethodService methods;

    public PaymentMethodController(PaymentMethodService methods) {
        this.methods = methods;
    }

    @GetMapping
    @Operation(summary = "결제수단 조회", description = "본인 목록을 이름·ID 오름차순으로 반환합니다. 기본 목록을 재생성하지 않습니다.")
    public ResponseEntity<PaymentMethodsResponse> list(@AuthenticationPrincipal AuthPrincipal principal, @RequestParam PaymentMethodDirection direction) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new PaymentMethodsResponse(methods.list(principal.userId(), direction)));
    }

    @PostMapping
    @Operation(summary = "결제수단 생성 또는 재사용", description = "앞뒤 공백 제거·대소문자 무시 비교로 같은 이름을 재사용합니다. 생성·재사용 모두 200입니다.")
    public ResponseEntity<PaymentMethodResponse> create(@AuthenticationPrincipal AuthPrincipal principal,
            @Valid @RequestBody PaymentMethodCreateInput input) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(methods.createOrReuse(principal.userId(), input.name(), input.direction()));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "결제수단 이름 수정", description = "기본 항목도 수정할 수 있습니다. 중복은 409 CONFLICT/name, 타인·미존재 ID는 404입니다.")
    public ResponseEntity<PaymentMethodResponse> update(@AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable String id, @Valid @RequestBody PaymentMethodNameInput input) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(methods.update(principal.userId(), parseId(id), input.name()));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "결제수단 삭제", description = "기본·사용자 항목 모두 삭제할 수 있습니다. 기록과 금액은 유지하고 결제수단 참조만 비웁니다. 성공은 204, 타인·미존재·재삭제 ID는 404입니다.")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable String id) {
        methods.delete(principal.userId(), parseId(id));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private Long parseId(String raw) {
        try {
            return ApiId.parse(raw).value();
        } catch (IllegalArgumentException error) {
            throw new ApiException(ErrorCode.VALIDATION);
        }
    }
}
