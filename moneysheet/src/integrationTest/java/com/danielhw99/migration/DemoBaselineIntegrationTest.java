package com.danielhw99.migration;

import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.demo.DemoAdminService;
import com.danielhw99.demo.DemoBaseline;
import java.sql.DriverManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DemoBaselineIntegrationTest extends DemoTestSupport {
    @Autowired DemoAdminService admin;
    @Autowired DemoBaseline baseline;
    @Autowired com.danielhw99.user.service.AccountService accounts;
    @Autowired com.danielhw99.banner.config.BannerProperties properties;
    AuthPrincipal actor;

    @BeforeEach void grant() {
        actor=AuthPrincipal.from(user());
        properties.setAdminPort(18081);
        jdbc.update("INSERT INTO admin_memberships(user_id,active,demo_management,granted_at) VALUES (?,TRUE,TRUE,NOW())",actor.userId());
    }

    MockHttpServletRequest request() {
        var request=new MockHttpServletRequest();
        request.setLocalPort(18081);
        request.getSession().setAttribute(AuthController.AUTHENTICATION_METHOD,"password");
        return request;
    }

    String payload() {
        return jdbc.queryForObject("SELECT payload FROM demo_account_baseline WHERE user_id=?",String.class,demo.getId());
    }

    @Test void missingBaselineDoesNotDeleteOrAdvanceRevision() {
        long owner=demo.getId();
        com.danielhw99.user.AccountFixture.seed(jdbc,owner);
        assertThatThrownBy(()->admin.reset(request(),actor,owner,1)).isInstanceOf(ApiException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM monthly_budgets WHERE user_id=?",Long.class,owner)).isOne();
        assertThat(settings.current().orElseThrow().revision()).isEqualTo(1);
    }

    @Test void restoresEveryFinancialTableAndClassificationWithoutChangingIdentityOrOtherOwner() {
        long owner=demo.getId(),other=user().getId();
        long budget=com.danielhw99.user.AccountFixture.seed(jdbc,owner);
        long otherBudget=com.danielhw99.user.AccountFixture.seed(jdbc,other);
        jdbc.update("INSERT INTO daily_balance_checks(user_id,balance_date,actual_balance,locked,created_at,updated_at) VALUES (?,'2026-11-01',1234,TRUE,NOW(6),NOW(6))",owner);
        var initialUser=users.findById(owner).orElseThrow();
        var state=admin.capture(request(),actor,owner,1);
        assertThat(state.baselineSaved()).isTrue();
        assertThat(state.revision()).isEqualTo(2);
        String original=payload();
        var initial=jdbc.queryForList("SELECT * FROM monthly_budgets WHERE user_id=?",owner);
        jdbc.update("UPDATE monthly_budgets SET living_budget_weekday=777 WHERE id=?",budget);
        jdbc.update("DELETE FROM categories WHERE user_id=?",owner);
        jdbc.update("DELETE FROM payment_methods WHERE user_id=?",owner);
        jdbc.update("UPDATE money_memos SET amount=999 WHERE monthly_budget_id=?",budget);
        jdbc.update("DELETE FROM fixed_payments WHERE fixed_budget_item_id IN (SELECT id FROM fixed_budget_items WHERE monthly_budget_id=?)",budget);
        jdbc.update("UPDATE daily_balance_checks SET actual_balance=0,locked=FALSE WHERE user_id=?",owner);
        var restored=admin.reset(request(),actor,owner,2);
        assertThat(restored.revision()).isEqualTo(3);
        assertThat(restored.changesAllowed()).isFalse();
        assertThat(payload()).isEqualTo(original);
        assertThat(jdbc.queryForList("SELECT * FROM monthly_budgets WHERE user_id=?",owner)).isEqualTo(initial);
        assertThat(jdbc.queryForObject("SELECT amount FROM money_memos WHERE monthly_budget_id=?",Long.class,budget)).isEqualTo(100);
        assertThat(jdbc.queryForObject("SELECT actual_balance FROM daily_balance_checks WHERE user_id=?",Long.class,owner)).isEqualTo(1234);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_methods WHERE user_id=?",Long.class,owner)).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories WHERE user_id=?",Long.class,owner)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM monthly_budgets WHERE id=?",Long.class,otherBudget)).isOne();
        assertThat(users.findById(owner).orElseThrow().getPasswordHash()).isEqualTo(initialUser.getPasswordHash());
        assertThat(users.findById(owner).orElseThrow().getSessionVersion()).isEqualTo(initialUser.getSessionVersion());
        // Re-capture serialization proves all whitelisted columns and rows were restored exactly.
        new TransactionTemplate(transactions).executeWithoutResult(s->baseline.capture(owner));
        assertThat(payload()).isEqualTo(original);
        jdbc.update("UPDATE monthly_budgets SET living_budget_weekday=888 WHERE id=?",budget);
        assertThatThrownBy(()->admin.reset(request(),actor,owner,2)).isInstanceOf(ApiException.class);
        assertThat(jdbc.queryForObject("SELECT living_budget_weekday FROM monthly_budgets WHERE id=?",Long.class,budget)).isEqualTo(888);
    }

    @Test void rejectsUnprivilegedCaptureAndStaleReplacement() {
        long owner=demo.getId();
        assertThatThrownBy(()->admin.capture(request(),AuthPrincipal.from(demo),owner,1)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->admin.capture(request(),actor,actor.userId(),1)).isInstanceOf(ApiException.class);
        admin.capture(request(),actor,owner,1);
        String original=payload();
        assertThatThrownBy(()->admin.capture(request(),actor,owner,1)).isInstanceOf(ApiException.class);
        assertThat(payload()).isEqualTo(original);
    }

    @Test void rejectsForeignOrCorruptSnapshotBeforeDeletingData() {
        long owner=demo.getId();
        long budget=com.danielhw99.user.AccountFixture.seed(jdbc,owner);
        admin.capture(request(),actor,owner,1);
        jdbc.update("UPDATE demo_account_baseline SET payload=JSON_SET(payload,'$.userId',?) WHERE user_id=?",actor.userId(),owner);
        assertThatThrownBy(()->admin.reset(request(),actor,owner,2)).isInstanceOf(ApiException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM monthly_budgets WHERE id=?",Long.class,budget)).isOne();
        assertThat(settings.current().orElseThrow().revision()).isEqualTo(2);
    }

    @Test void lateRestoreFailureRollsBackDeletionAndRevision() throws Exception {
        long owner=demo.getId();
        long budget=com.danielhw99.user.AccountFixture.seed(jdbc,owner);
        admin.capture(request(),actor,owner,1);
        jdbc.update("UPDATE money_memos SET amount=777 WHERE monthly_budget_id=?",budget);
        // Trigger DDL with binary logging requires this disposable container's root account.
        // The application operation itself still uses the normal datasource account.
        try (var connection = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
             var statement = connection.createStatement()) {
            statement.execute("CREATE TRIGGER fail_demo_restore BEFORE INSERT ON money_memos FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='test restore failure'");
            try {
                assertThatThrownBy(()->admin.reset(request(),actor,owner,2)).isInstanceOf(RuntimeException.class);
                assertThat(jdbc.queryForObject("SELECT amount FROM money_memos WHERE monthly_budget_id=?",Long.class,budget)).isEqualTo(777);
                assertThat(settings.current().orElseThrow().revision()).isEqualTo(2);
            } finally {statement.execute("DROP TRIGGER fail_demo_restore");}
        }
    }

    @Test void accountDeletionRemovesBaselineAndRejoiningCannotInheritIt() {
        long owner=demo.getId();
        admin.capture(request(),actor,owner,1);
        jdbc.update("UPDATE demo_account SET changes_allowed=TRUE WHERE user_id=?",owner);
        accounts.deleteConfirmedAccount(owner,owner);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM demo_account_baseline WHERE user_id=?",Long.class,owner)).isZero();
        assertThat(settings.current()).isEmpty();
        assertThat(users.findById(actor.userId())).isPresent();
    }
}
