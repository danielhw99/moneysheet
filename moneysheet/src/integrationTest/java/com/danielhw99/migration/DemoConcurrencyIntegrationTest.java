package com.danielhw99.migration;

import com.danielhw99.auth.VerificationTestSupport;
import com.danielhw99.auth.controller.AuthController;
import com.danielhw99.auth.reset.PasswordResetService;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.balance.service.DailyBalanceCheckService;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.demo.DemoAdminService;
import com.danielhw99.user.email.EmailChangeService;
import com.danielhw99.user.service.AccountService;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

class DemoConcurrencyIntegrationTest extends DemoTestSupport {
    @Autowired DemoAdminService admin;
    @Autowired com.danielhw99.demo.DemoBaseline baseline;
    @Autowired AccountService accounts;
    @Autowired EmailChangeService emails;
    @Autowired PasswordResetService recovery;
    @Autowired VerificationTestSupport.Mailbox mailbox;
    @Autowired DailyBalanceCheckService balances;
    @Autowired com.danielhw99.banner.config.BannerProperties properties;
    AuthPrincipal actor;
    long owner;

    @BeforeEach void grant() {
        owner = demo.getId();
        actor = AuthPrincipal.from(user());
        properties.setAdminPort(18081);
        jdbc.update("INSERT INTO admin_memberships(user_id,active,demo_management,granted_at) VALUES (?,TRUE,TRUE,NOW())",actor.userId());
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status -> baseline.capture(demo.getId()));
    }

    MockHttpServletRequest request() {
        var request = new MockHttpServletRequest();
        request.setLocalPort(18081);
        request.getSession().setAttribute(AuthController.AUTHENTICATION_METHOD,"password");
        return request;
    }

    void awaitOwnerWait() {
        String sql = """
                SELECT COUNT(*) FROM performance_schema.data_lock_waits w JOIN performance_schema.data_locks l
                ON l.ENGINE=w.ENGINE AND l.ENGINE_LOCK_ID=w.BLOCKING_ENGINE_LOCK_ID
                WHERE l.OBJECT_SCHEMA=? AND l.OBJECT_NAME='users' AND l.INDEX_NAME='PRIMARY' AND l.LOCK_DATA=?
                """;
        try (var connection = DriverManager.getConnection(MYSQL.getJdbcUrl(),"root",MYSQL.getPassword());
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, MYSQL.getDatabaseName());
            statement.setString(2, Long.toString(owner));
            long deadline = System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
            while (System.nanoTime()<deadline) {
                try (var rows = statement.executeQuery()) {
                    if (rows.next() && rows.getInt(1)>0) return;
                }
                Thread.sleep(20);
            }
            throw new AssertionError("Owner row wait not observed");
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
    }

    void queuedBehindDisable(Runnable action, ErrorCode expected) {
        long revision = settings.current().orElseThrow().revision();
        admin.update(request(),actor,owner,revision,true);
        try (var pool = Executors.newSingleThreadExecutor()) {
            var pending = new AtomicReference<Future<?>>();
            new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                users.findWithLockingById(owner).orElseThrow();
                pending.set(pool.submit(action));
                awaitOwnerWait();
                admin.update(request(),actor,owner,revision+1,false);
            });
            assertThatThrownBy(() -> pending.get().get(15,TimeUnit.SECONDS))
                    .cause().isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(expected);
        }
    }

    @Test void stalePasswordDeletionAndSecondAdminWriteCannotWinAfterDisable() {
        queuedBehindDisable(() -> accounts.changePassword(owner,PASSWORD,"Changed-test-95!"),ErrorCode.DEMO_ACCOUNT_PROTECTED);
        queuedBehindDisable(() -> accounts.deleteConfirmedAccount(owner,owner),ErrorCode.DEMO_ACCOUNT_PROTECTED);
        var second = AuthPrincipal.from(user());
        jdbc.update("INSERT INTO admin_memberships(user_id,active,demo_management,granted_at) VALUES (?,TRUE,TRUE,NOW())",second.userId());
        long next = settings.current().orElseThrow().revision()+1;
        queuedBehindDisable(() -> admin.update(request(),second,owner,next,true),ErrorCode.CONFLICT);
        var saved = users.findById(owner).orElseThrow();
        assertThat(saved.getSessionVersion()).isZero();
        assertThat(saved.getPasswordHash()).isEqualTo(demo.getPasswordHash());
    }

    @Test void proofsIssuedWhileAllowedCannotChangeIdentityAfterDisable() {
        admin.update(request(),actor,owner,1,true);
        String email = demo.getEmail();
        var sent = recovery.request(email);
        var proof = recovery.confirm(email,sent.challengeId(),mailbox.codes.get(email));
        var code = new AtomicReference<String>();
        doAnswer(call -> {code.set(call.getArgument(1));return null;}).when(changeMail).verification(anyString(),anyString());
        var principal = AuthPrincipal.from(demo);
        String next = "new-" + email;
        var challenge = emails.request(principal,next,PASSWORD,null);
        var token = emails.confirm(principal,challenge.challengeId(),code.get());
        queuedBehindDisable(() -> emails.change(principal,next,token.verificationToken()),ErrorCode.DEMO_ACCOUNT_PROTECTED);
        queuedBehindDisable(() -> recovery.reset(email,proof.verificationToken(),"Changed-test-95!"),ErrorCode.VALIDATION);
        assertThat(users.findById(owner).orElseThrow().getEmail()).isEqualTo(email);
    }

    @Test void rollbackRestoresDataAndRevisionAndQueuedWriteRunsAfterReset() throws Exception {
        var day = LocalDate.now().minusDays(2);
        balances.save(owner,day,10L,true);
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            admin.reset(request(),actor,owner,1);
            tx.setRollbackOnly();
        });
        assertThat(balances.get(owner,day).actualBalance()).isEqualTo(10L);
        try (var pool = Executors.newSingleThreadExecutor()) {
            var pending = new AtomicReference<Future<?>>();
            new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                admin.reset(request(),actor,owner,1);
                pending.set(pool.submit(() -> balances.save(owner,day,20L,true)));
                awaitOwnerWait();
            });
            pending.get().get(15,TimeUnit.SECONDS);
        }
        assertThat(balances.get(owner,day).actualBalance()).isEqualTo(20L);
        assertThat(settings.current().orElseThrow().revision()).isEqualTo(2);
    }

    @Test void deletionAndReregistrationDoNotReassignProtection() {
        admin.update(request(),actor,owner,1,true);
        accounts.deleteConfirmedAccount(owner,owner);
        assertThat(settings.current()).isEmpty();
        var replacement = user();
        replacement.changeEmail(demo.getEmail());
        users.saveAndFlush(replacement);
        assertThat(settings.changesAllowed(replacement.getId())).isTrue();
        assertThat(settings.current()).isEmpty();
    }
}
