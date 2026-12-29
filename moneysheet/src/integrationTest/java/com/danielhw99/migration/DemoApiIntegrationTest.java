package com.danielhw99.migration;

import com.danielhw99.banner.config.BannerProperties;
import com.danielhw99.user.entity.User;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DemoApiIntegrationTest extends DemoTestSupport {
    static final String URL = "/api/v1/admin/demo-account";
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired BannerProperties properties;
    User admin;
    MockHttpSession session;

    @BeforeEach void authorize() throws Exception {
        properties.setAdminPort(18081);
        admin = user();
        jdbc.update("INSERT INTO admin_memberships(user_id,active,demo_management,granted_at) VALUES (?,TRUE,TRUE,NOW())",admin.getId());
        session = login(admin);
    }

    MockHttpSession login(User owner) throws Exception {
        return (MockHttpSession) mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(Map.of("email",owner.getEmail(),"password",PASSWORD,"rememberMe",false))))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }

    MockHttpServletRequestBuilder internal(MockHttpServletRequestBuilder request) {
        return request.with(r -> { r.setLocalPort(18081); return r; });
    }

    MockHttpServletRequestBuilder toggle(long id) {
        return internal(put(URL).session(session).contentType("application/json").content(json.writeValueAsString(
                Map.of("expectedUserId",Long.toString(id),"revision",1,"changesAllowed",true))));
    }

    @Test void ownPolicyDoesNotAcceptAnotherOwner() throws Exception {
        String path = "/api/v1/me/account-policy";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).session(login(demo))).andExpect(status().isOk())
                .andExpect(jsonPath("$.changesAllowed").value(false))
                .andExpect(jsonPath("$.reason").value("DEMO_ACCOUNT_PROTECTED"));
        mvc.perform(get(path).session(session).param("userId",demo.getId().toString()))
                .andExpect(jsonPath("$.userId").value(admin.getId().toString()))
                .andExpect(jsonPath("$.changesAllowed").value(true));
    }

    @Test void separatePermissionAndDirectSessionRequired() throws Exception {
        mvc.perform(internal(get(URL))).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).session(session)).andExpect(status().isNotFound());
        mvc.perform(internal(get(URL).session(login(demo)))).andExpect(status().isForbidden());
        mvc.perform(internal(get("/api/v1/admin/me").session(session))).andExpect(jsonPath("$.permissions[2]").value("demo:manage"));
        jdbc.update("UPDATE admin_memberships SET demo_management=FALSE WHERE user_id=?",admin.getId());
        mvc.perform(internal(get(URL).session(session))).andExpect(status().isForbidden());
        mvc.perform(internal(get("/api/v1/admin/me").session(session))).andExpect(status().isOk());
    }

    @Test void requiresCsrfAndFreshTargetAndPersistsAfterLogin() throws Exception {
        mvc.perform(toggle(demo.getId())).andExpect(status().isForbidden());
        mvc.perform(toggle(admin.getId()).with(csrf())).andExpect(status().isConflict());
        mvc.perform(toggle(demo.getId()).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2));
        mvc.perform(toggle(demo.getId()).with(csrf())).andExpect(status().isConflict());
        mvc.perform(internal(get(URL).session(login(admin)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.changesAllowed").value(true)).andExpect(jsonPath("$.userId").value(demo.getId().toString()));
    }
}
