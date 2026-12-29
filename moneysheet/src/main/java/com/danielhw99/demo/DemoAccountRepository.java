package com.danielhw99.demo;

import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DemoAccountRepository {
    public record State(long userId, String email, boolean changesAllowed, long revision) { }

    private final JdbcTemplate jdbc;

    public DemoAccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<State> current() {
        return jdbc.query("""
                SELECT d.user_id, u.email, d.changes_allowed, d.revision
                FROM demo_account d JOIN users u ON u.id=d.user_id
                """, (row, index) -> new State(row.getLong(1), row.getString(2),
                        row.getBoolean(3), row.getLong(4))).stream().findFirst();
    }

    // The caller already holds the owner lock. Use a current read even after a snapshot lookup.
    public boolean changesAllowed(long userId) {
        return jdbc.query("SELECT changes_allowed FROM demo_account WHERE user_id=? FOR SHARE",
                (row, index) -> row.getBoolean(1), userId).stream().findFirst().orElse(true);
    }

    public State advance(long userId, long revision, Boolean changesAllowed) {
        int updated = jdbc.update("""
                UPDATE demo_account SET changes_allowed=COALESCE(?,changes_allowed), revision=revision+1
                WHERE user_id=? AND revision=?
                """, changesAllowed, userId, revision);
        if (updated != 1) throw new ApiException(ErrorCode.CONFLICT);
        return current().orElseThrow(() -> new ApiException(ErrorCode.CONFLICT));
    }
}
