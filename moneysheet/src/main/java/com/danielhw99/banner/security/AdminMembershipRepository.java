package com.danielhw99.banner.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AdminMembershipRepository {
    private final JdbcTemplate jdbc;
    public AdminMembershipRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public boolean managesDemo(Long id, long version) {
        return !jdbc.query("""
                SELECT a.user_id FROM admin_memberships a JOIN users u ON u.id=a.user_id
                WHERE a.user_id=? AND a.active=TRUE AND a.demo_management=TRUE
                  AND u.session_version=? FOR SHARE
                """, (row, index) -> row.getLong(1), id, version).isEmpty();
    }

    public boolean isActive(Long userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM admin_memberships WHERE user_id=? AND active=TRUE)",
                Boolean.class, userId));
    }
}
