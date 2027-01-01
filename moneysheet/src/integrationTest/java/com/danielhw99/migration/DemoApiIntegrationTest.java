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
import static org.assertj.core.api.Assertions.assertThat;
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
    @Autowired com.danielhw99.demo.DemoBaseline baseline;
    @Autowired BannerProperties properties;
    User admin;
    MockHttpSession session;

    @BeforeEach void authorize() throws Exception {
        properties.setAdminPort(18081);
        admin = user();
        jdbc.update("INSERT INTO admin_memberships(user_id,active,demo_management,granted_at) VALUES (?,TRUE,TRUE,NOW())",admin.getId());
        session = login(admin);
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status -> baseline.capture(demo.getId()));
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

    @Autowired com.danielhw99.budget.service.BudgetService budgets;
    @Autowired com.danielhw99.balance.service.DailyBalanceCheckService balances;

    MockHttpServletRequestBuilder reset(long owner) {
        return internal(post(URL+"/restore").session(session).contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedUserId",Long.toString(owner),"revision",1))));
    }

    @Test void resetPreservesIdentityAndRejectsReplayAfterNewWork() throws Exception {
        var month = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Seoul"));
        long owner = demo.getId();
        budgets.prepare(owner,month);
        balances.save(owner,month.atDay(1),45L,true);
        balances.save(admin.getId(),month.atDay(1),90L,true);
        mvc.perform(reset(owner)).andExpect(status().isForbidden());
        mvc.perform(reset(admin.getId()).with(csrf())).andExpect(status().isConflict());
        mvc.perform(reset(owner).with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(2)).andExpect(jsonPath("$.changesAllowed").value(false));
        assertThat(balances.get(owner,month.atDay(1)).actualBalance()).isNull();
        assertThat(balances.get(admin.getId(),month.atDay(1)).actualBalance()).isEqualTo(90L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM monthly_budgets WHERE user_id=?",Long.class,owner)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_methods WHERE user_id=?",Long.class,owner)).isEqualTo(6L);
        assertThat(budgets.prepare(owner,month).status()).isEqualTo("draft");
        balances.save(owner,month.atDay(1),75L,true);
        mvc.perform(reset(owner).with(csrf())).andExpect(status().isConflict());
        assertThat(balances.get(owner,month.atDay(1)).actualBalance()).isEqualTo(75L);
    }

    @Test void restoreKeepsGoogleIdentityAndRestoresBaselineClassification() throws Exception {
        long id = demo.getId();
        long budget = com.danielhw99.user.AccountFixture.seed(jdbc,id);
        jdbc.update("INSERT INTO google_accounts(user_id,subject,email,created_at,updated_at) VALUES (?,?,?,NOW(),NOW())",
                id, "test-"+id, demo.getEmail());
        jdbc.update("INSERT INTO user_profile_images(user_id,image_data) VALUES (?,?)",id,new byte[]{1,2,3});
        mvc.perform(reset(id).session(login(demo)).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(reset(id).with(csrf())).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM monthly_budgets WHERE id=?",Long.class,budget)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories WHERE user_id=?",Long.class,id)).isZero();
        for (String table : java.util.List.of("google_accounts","user_profile_images")) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE user_id=?",Long.class,id)).isOne();
        }
        var saved = users.findById(id).orElseThrow();
        assertThat(saved.getSessionVersion()).isZero();
        assertThat(saved.getNickname()).isEqualTo(demo.getNickname());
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

    @Test void baselineCaptureRequiresInternalDirectAdminCsrfAndFreshOwner() throws Exception {
        String body=json.writeValueAsString(Map.of("expectedUserId",demo.getId().toString(),"revision",1));
        mvc.perform(internal(post(URL+"/baseline").with(csrf()).contentType("application/json").content(body))).andExpect(status().isUnauthorized());
        mvc.perform(post(URL+"/baseline").session(session).with(csrf()).contentType("application/json").content(body)).andExpect(status().isNotFound());
        mvc.perform(internal(post(URL+"/baseline").session(login(demo)).with(csrf()).contentType("application/json").content(body))).andExpect(status().isForbidden());
        mvc.perform(internal(post(URL+"/baseline").session(session).contentType("application/json").content(body))).andExpect(status().isForbidden());
        mvc.perform(internal(post(URL+"/baseline").session(session).with(csrf()).contentType("application/json").content(body)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.baselineSaved").value(true)).andExpect(jsonPath("$.revision").value(2));
        mvc.perform(internal(post(URL+"/baseline").session(session).with(csrf()).contentType("application/json").content(body))).andExpect(status().isConflict());
    }
}
