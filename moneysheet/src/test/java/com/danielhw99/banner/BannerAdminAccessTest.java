package com.danielhw99.banner;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.banner.security.AdminMembershipRepository;
import com.danielhw99.banner.security.BannerAdminAccess;
import com.danielhw99.common.error.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class BannerAdminAccessTest {
    @Test void disabledOrPublicPortNeverTrustsAdminHeaders() {
        var properties = new BannerProperties();
        var memberships = mock(AdminMembershipRepository.class);
        var access = new BannerAdminAccess(properties, memberships);
        var request = new MockHttpServletRequest();
        request.setLocalPort(8080);
        request.addHeader("X-Forwarded-Port", "18081");
        request.addHeader("X-Admin", "true");
        request.addHeader("X-Forwarded-For", "100.123.112.112");
        when(memberships.isActive(1L)).thenReturn(true);
        var principal = new AuthPrincipal(1L, "operator@example.invalid", "operator");
        assertThatThrownBy(() -> access.require(request, principal)).isInstanceOf(ApiException.class);
        properties.setEnabled(true);
        properties.setAdminPort(18081);
        assertThatThrownBy(() -> access.require(request, principal)).isInstanceOf(ApiException.class);
    }

    @Test void internalPortStillRequiresFreshAuthenticationAndCurrentMembership() {
        var properties = new BannerProperties();
        properties.setEnabled(true);
        properties.setAdminPort(18081);
        var memberships = mock(AdminMembershipRepository.class);
        var access = new BannerAdminAccess(properties, memberships);
        var request = new MockHttpServletRequest();
        request.setLocalPort(18081);
        var principal = new AuthPrincipal(1L, "operator@example.invalid", "operator");
        assertThatThrownBy(() -> access.require(request, null)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> access.require(request, principal)).isInstanceOf(ApiException.class);
        when(memberships.isActive(1L)).thenReturn(true);
        access.require(request, principal);
        assertThatThrownBy(() -> access.require(request, principal.withRememberSelector("old-proof")))
                .isInstanceOf(ApiException.class);
        when(memberships.isActive(1L)).thenReturn(false);
        assertThatThrownBy(() -> access.require(request, principal)).isInstanceOf(ApiException.class);
    }
    @Test void googleAuthenticatedSessionCannotUseInternalAdministration() {
        var properties=new BannerProperties();properties.setEnabled(true);properties.setAdminPort(18081);
        var memberships=mock(AdminMembershipRepository.class);when(memberships.isActive(1L)).thenReturn(true);
        var request=new MockHttpServletRequest();request.setLocalPort(18081);
        request.getSession().setAttribute(com.danielhw99.auth.controller.AuthController.AUTHENTICATION_METHOD,"google");
        assertThatThrownBy(()->new BannerAdminAccess(properties,memberships).require(request,new AuthPrincipal(1L,"operator@example.invalid","operator"))).isInstanceOf(ApiException.class);
    }
}
