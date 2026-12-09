package com.danielhw99.banner.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AdminMembershipRepository {
    private final JdbcTemplate jdbc;
    public AdminMembershipRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public boolean isActive(Long userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM admin_memberships WHERE user_id=? AND active=TRUE)",
                Boolean.class, userId));
    }
}
