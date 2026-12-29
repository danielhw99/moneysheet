package com.danielhw99.migration;

import java.sql.Connection;
import java.sql.SQLException;

/** Operator-only commands. AdminAccess owns the transaction. */
final class DemoAccess {
    private DemoAccess() { }

    private static String lockVerified(Connection connection, long id) throws SQLException {
        try (var query = connection.prepareStatement(
                "SELECT email_key FROM users WHERE id=? AND email_verified=TRUE FOR UPDATE")) {
            query.setLong(1, id);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new IllegalArgumentException();
                return rows.getString(1);
            }
        }
    }

    static void rejectDemo(Connection connection, long id) throws SQLException {
        try (var query = connection.prepareStatement("SELECT 1 FROM demo_account WHERE user_id=? FOR SHARE")) {
            query.setLong(1, id);
            try (var rows = query.executeQuery()) {
                if (rows.next()) throw new IllegalArgumentException();
            }
        }
    }

    static void bind(Connection connection, long id, String expectedEmail) throws SQLException {
        if (!lockVerified(connection, id).equals(expectedEmail.strip().toLowerCase(java.util.Locale.ROOT)))
            throw new IllegalArgumentException();
        try (var insert = connection.prepareStatement("""
                INSERT INTO demo_account(user_id) SELECT ? WHERE NOT EXISTS
                (SELECT 1 FROM admin_memberships WHERE user_id=? AND active=TRUE)
                """)) {
            insert.setLong(1, id);
            insert.setLong(2, id);
            if (insert.executeUpdate() != 1) throw new IllegalArgumentException();
        }
    }

    static void manage(Connection connection, long id, boolean grant) throws SQLException {
        lockVerified(connection, id);
        rejectDemo(connection, id);
        try (var update = connection.prepareStatement("""
                UPDATE admin_memberships SET demo_management=?
                WHERE user_id=? AND active=TRUE AND demo_management<>?
                """)) {
            update.setBoolean(1, grant);
            update.setLong(2, id);
            update.setBoolean(3, grant);
            if (update.executeUpdate() != 1) throw new IllegalArgumentException();
        }
        try (var update = connection.prepareStatement("UPDATE users SET session_version=session_version+1 WHERE id=?")) {
            update.setLong(1, id);
            update.executeUpdate();
        }
    }
}
