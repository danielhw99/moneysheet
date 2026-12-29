package com.danielhw99.demo;

import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.error.ErrorCode;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AccountPolicyController {
    public record AccountPolicy(ApiId userId, boolean changesAllowed, String reason) { }

    private final DemoPolicy policy;

    public AccountPolicyController(DemoPolicy policy) {
        this.policy = policy;
    }

    @GetMapping("/api/v1/me/account-policy")
    @Transactional
    public ResponseEntity<AccountPolicy> read(@AuthenticationPrincipal AuthPrincipal principal) {
        boolean blocked = policy.blocked(principal.userId());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                new AccountPolicy(new ApiId(principal.userId()), !blocked,
                        blocked ? ErrorCode.DEMO_ACCOUNT_PROTECTED.name() : null));
    }
}
