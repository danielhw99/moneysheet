package com.danielhw99.migration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** Explicit operator-only tooling; never included in the app runtime. */
public final class AdminAccess {
    private AdminAccess() { }
    public static void main(String[] args) {
        try {
            if (args.length != 2 || !java.util.Set.of("grant", "revoke", "grant-demo", "revoke-demo", "bind-demo").contains(args[0])
                    || !args[1].matches("[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
            long id = Long.parseLong(args[1]);
            String url = required("MIGRATION_DB_URL"), username = required("MIGRATION_DB_USERNAME");
            if (!url.startsWith("jdbc:mysql://") || !username.equals("moneysheet_migration"))
                throw new IllegalArgumentException();
            try (var connection = DriverManager.getConnection(url, username, required("MIGRATION_DB_PASSWORD"))) {
                connection.setAutoCommit(false);
                try {
                    switch (args[0]) {
                        case "bind-demo" -> DemoAccess.bind(connection, id, required("DEMO_EXPECTED_EMAIL"));
                        case "grant-demo", "revoke-demo" -> DemoAccess.manage(connection, id, args[0].equals("grant-demo"));
                        default -> change(connection, id, args[0].equals("grant"));
                    }
                    connection.commit();
                } catch (Exception failure) { connection.rollback(); throw failure; }
            }
            System.out.println("Admin membership operation completed. Sign in again; no passwords were printed.");
        } catch (Exception failure) {
            System.err.println("Admin membership operation failed. Check explicit target, verified user ID and schema; details omitted.");
            System.exit(1);
        }
    }
    static void change(Connection connection, long id, boolean grant) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT email_verified FROM users WHERE id=? FOR UPDATE")) {
            statement.setLong(1, id);
            try (var rows = statement.executeQuery()) {
                if (!rows.next() || grant && !rows.getBoolean(1)) throw new IllegalArgumentException();
            }
        }
        if (grant) DemoAccess.rejectDemo(connection, id);
        Boolean active = null;
        try (var statement = connection.prepareStatement("SELECT active FROM admin_memberships WHERE user_id=?")) {
            statement.setLong(1, id);
            try (var rows = statement.executeQuery()) { if (rows.next()) active = rows.getBoolean(1); }
        }
        if (Boolean.valueOf(grant).equals(active) || !grant && active == null) return;
        var now = LocalDateTime.now(ZoneOffset.UTC);
        if (active == null) {
            try (var statement = connection.prepareStatement("INSERT INTO admin_memberships(user_id,active,granted_at) VALUES(?,TRUE,?)")) {
                statement.setLong(1, id); statement.setObject(2, now); statement.executeUpdate();
            }
        } else {
            String query = grant
                    ? "UPDATE admin_memberships SET active=TRUE,granted_at=?,revoked_at=NULL WHERE user_id=?"
                    : "UPDATE admin_memberships SET active=FALSE,demo_management=FALSE,revoked_at=? WHERE user_id=?";
            try (var statement = connection.prepareStatement(query)) {
                statement.setObject(1, now); statement.setLong(2, id); statement.executeUpdate();
            }
        }
        try (var statement = connection.prepareStatement("UPDATE users SET session_version=session_version+1 WHERE id=?")) {
            statement.setLong(1, id); statement.executeUpdate();
        }
        try (var statement = connection.prepareStatement("INSERT INTO banner_changes(action,snapshot,created_at) VALUES(?,?,?)")) {
            statement.setString(1, grant ? "admin.granted" : "admin.revoked");
            statement.setString(2, "{\"targetUserId\":\"" + id + "\"}");
            statement.setObject(3, now); statement.executeUpdate();
        }
    }
    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException();
        return value;
    }
}
