package com.danielhw99.demo;

import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.banner.security.BannerAdminAccess;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class DemoAdminService {
    private final BannerAdminAccess access;
    private final DemoAccountRepository settings;
    private final UserRepository users;

    private final DemoBaseline baseline;

    public DemoAdminService(BannerAdminAccess access, DemoAccountRepository settings, UserRepository users, DemoBaseline baseline) {
        this.baseline = baseline;
        this.access = access;
        this.settings = settings;
        this.users = users;
    }

    public DemoAccountRepository.State read(HttpServletRequest request, AuthPrincipal actor) {
        access.require(request, actor);
        if (!access.managesDemo(request, actor)) throw new ApiException(ErrorCode.FORBIDDEN);
        return settings.current().orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    private void lockTarget(HttpServletRequest request, AuthPrincipal actor, long owner) {
        if (read(request, actor).userId() != owner || users.findWithLockingById(owner).isEmpty())
            throw new ApiException(ErrorCode.CONFLICT);
    }

    public DemoAccountRepository.State reset(HttpServletRequest request, AuthPrincipal actor,
                                              long owner, long revision) {
        lockTarget(request, actor, owner);
        var result = settings.advance(owner, revision, null);
        baseline.restore(owner);
        return result;
    }

    public DemoAccountRepository.State capture(HttpServletRequest request, AuthPrincipal actor, long owner, long revision) {
        lockTarget(request, actor, owner);
        settings.advance(owner, revision, null);
        baseline.capture(owner);
        return settings.current().orElseThrow(() -> new ApiException(ErrorCode.CONFLICT));
    }

    public DemoAccountRepository.State update(HttpServletRequest request, AuthPrincipal actor,
                                               long owner, long revision, boolean allowed) {
        lockTarget(request, actor, owner);
        return settings.advance(owner, revision, allowed);
    }
}
