package com.danielhw99.banner.security;

import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

@Service
public class BannerAdminAccess {
    private final BannerProperties properties;
    private final AdminMembershipRepository memberships;
    public BannerAdminAccess(BannerProperties properties, AdminMembershipRepository memberships) {
        this.properties = properties;
        this.memberships = memberships;
    }
    public boolean managesDemo(HttpServletRequest request, AuthPrincipal user) {
        var session = request.getSession(false);
        return session != null && "password".equals(session.getAttribute(
                com.danielhw99.auth.controller.AuthController.AUTHENTICATION_METHOD))
                && memberships.managesDemo(user.userId(), user.sessionVersion());
    }

    public void require(HttpServletRequest request, AuthPrincipal user) {
        // Local connector information cannot be supplied by X-Forwarded-* headers.
        if (!properties.isEnabled() || properties.getAdminPort() == 0
                || request.getLocalPort() != properties.getAdminPort()) throw new ApiException(ErrorCode.NOT_FOUND);
        if (user == null) throw new ApiException(ErrorCode.UNAUTHENTICATED);
        var session=request.getSession(false);
        if (session!=null && "google".equals(session.getAttribute(com.danielhw99.auth.controller.AuthController.AUTHENTICATION_METHOD))) throw new ApiException(ErrorCode.FORBIDDEN);
        if (user.rememberSelector() != null || !memberships.isActive(user.userId()))
            throw new ApiException(ErrorCode.FORBIDDEN);
    }
}
