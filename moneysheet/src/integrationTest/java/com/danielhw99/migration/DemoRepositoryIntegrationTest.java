package com.danielhw99.migration;

import com.danielhw99.common.error.ApiException;
import com.danielhw99.demo.DemoAccountRepository.State;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DemoRepositoryIntegrationTest extends DemoTestSupport {
    @Test void onlyOneVerifiedTargetAndNoImplicitAdminPrivileges() {
        var other = user();
        assertThat(settings.current()).contains(new State(demo.getId(), demo.getEmail(), false, 1));
        assertThat(settings.changesAllowed(other.getId())).isTrue();
        assertThatThrownBy(() -> bind(other, demo.getEmail())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> bind(other, other.getEmail())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status ->
            jdbc.execute((ConnectionCallback<Void>) connection -> {
                AdminAccess.change(connection, demo.getId(), true);
                return null;
            }))).isInstanceOf(IllegalArgumentException.class);
        jdbc.update("DELETE FROM demo_account");
        jdbc.update("INSERT INTO admin_memberships(user_id,active,granted_at) VALUES (?,TRUE,NOW())", other.getId());
        assertThatThrownBy(() -> bind(other, other.getEmail())).isInstanceOf(IllegalArgumentException.class);
        assertThat(settings.current()).isEmpty();
    }

    @Test void explicitPermissionChangesInvalidateSessionsAndRegrantDoesNotRestoreIt() {
        var manager = user();
        long id = manager.getId();
        new TransactionTemplate(transactions).executeWithoutResult(status ->
            jdbc.execute((ConnectionCallback<Void>) connection -> {
                AdminAccess.change(connection,id,true);
                DemoAccess.manage(connection,id,true);
                assertThat(jdbc.queryForObject("SELECT demo_management FROM admin_memberships WHERE user_id=?",Boolean.class,id)).isTrue();
                AdminAccess.change(connection,id,false);
                AdminAccess.change(connection,id,true);
                return null;
            }));
        assertThat(users.findById(id).orElseThrow().getSessionVersion()).isEqualTo(4L);
        assertThat(jdbc.queryForObject("SELECT demo_management FROM admin_memberships WHERE user_id=?",Boolean.class,id)).isFalse();
    }

    @Test void updateIsVersionedAndRollsBack() {
        long id = demo.getId();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            settings.advance(id, 1, true);
            assertThat(settings.changesAllowed(id)).isTrue();
            status.setRollbackOnly();
        });
        assertThat(settings.changesAllowed(id)).isFalse();
        settings.advance(id, 1, true);
        assertThatThrownBy(() -> settings.advance(id, 1, false)).isInstanceOf(ApiException.class);
        assertThat(settings.current()).contains(new State(id, demo.getEmail(), true, 2));
    }
}
