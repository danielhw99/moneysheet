package com.danielhw99.user.service;

import jakarta.persistence.EntityManager;

public final class FinancialRecords {
    private FinancialRecords() { }

    // The caller must authorize the operation and hold the owner's user row lock.
    public static void clear(EntityManager em, long owner) {
        delete(em, owner, """
                DELETE p FROM fixed_payments p JOIN fixed_budget_items i ON i.id=p.fixed_budget_item_id
                JOIN monthly_budgets b ON b.id=i.monthly_budget_id WHERE b.user_id=:owner
                """);
        for (String table : new String[]{"main_transactions","money_memos","monthly_cash_flows","fixed_budget_items"}) {
            delete(em, owner, "DELETE c FROM " + table +
                    " c JOIN monthly_budgets b ON b.id=c.monthly_budget_id WHERE b.user_id=:owner");
        }
        delete(em, owner, "DELETE FROM daily_balance_checks WHERE user_id=:owner");
        delete(em, owner, "DELETE FROM monthly_budgets WHERE user_id=:owner");
    }

    private static void delete(EntityManager em, long owner, String sql) {
        em.createNativeQuery(sql).setParameter("owner", owner).executeUpdate();
    }
}
