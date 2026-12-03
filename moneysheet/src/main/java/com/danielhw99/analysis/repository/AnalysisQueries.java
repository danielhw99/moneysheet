package com.danielhw99.analysis.repository;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.danielhw99.transaction.api.TransactionDirectionValue;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AnalysisQueries {
    private final NamedParameterJdbcTemplate jdbc;
    public AnalysisQueries(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public record MonthRow(YearMonth month,String status) {}
    public record RawGroup(Long id,String name,BigDecimal amount) {}
    public List<MonthRow> months(Long owner) {
        return jdbc.query("SELECT month_start,setup_status FROM monthly_budgets WHERE user_id=:owner ORDER BY month_start DESC",
                Map.of("owner",owner),(rs,index)->new MonthRow(YearMonth.from(rs.getDate("month_start").toLocalDate()),rs.getString("setup_status").toLowerCase(Locale.ROOT)));
    }
    private Map<String,Object> params(Long owner,Long budget,YearMonth month) {
        return Map.of("owner",owner,"budget",budget,"start",month.atDay(1),"end",month.plusMonths(1).atDay(1));
    }
    public List<RawGroup> transactionMethods(Long owner,Long budget,YearMonth month,TransactionDirectionValue direction) {
        var args=new java.util.HashMap<>(params(owner,budget,month));args.put("direction",direction.name());
        return jdbc.query("""
                SELECT m.id,m.name,SUM(t.amount) AS amount
                FROM main_transactions t
                LEFT JOIN payment_methods m ON m.id=t.payment_method_id AND m.user_id=:owner AND m.direction=:direction
                WHERE t.monthly_budget_id=:budget AND t.direction=:direction
                  AND t.occurred_on>=:start AND t.occurred_on<:end
                GROUP BY m.id,m.name
                """,args,(rs,index)->new RawGroup(rs.getObject("id",Long.class),rs.getString("name"),rs.getBigDecimal("amount")));
    }
    public List<RawGroup> fixedMethods(Long owner,Long budget,YearMonth month) {
        return jdbc.query("""
                SELECT m.id,m.name,SUM(p.amount) AS amount
                FROM fixed_payments p JOIN fixed_budget_items i ON i.id=p.fixed_budget_item_id
                LEFT JOIN payment_methods m ON m.id=p.payment_method_id AND m.user_id=:owner AND m.direction='EXPENSE'
                WHERE i.monthly_budget_id=:budget AND p.occurred_on>=:start AND p.occurred_on<:end
                GROUP BY m.id,m.name
                """,params(owner,budget,month),(rs,index)->new RawGroup(rs.getObject("id",Long.class),rs.getString("name"),rs.getBigDecimal("amount")));
    }

    public List<RawGroup> transactionCategories(Long owner,Long budget,YearMonth month,TransactionDirectionValue direction) {
        var args=new java.util.HashMap<>(params(owner,budget,month));args.put("direction",direction.name());
        return jdbc.query("""
                SELECT c.id,c.name,SUM(t.amount) AS amount
                FROM main_transactions t
                LEFT JOIN categories c ON c.id=t.category_id AND c.user_id=:owner
                  AND c.scope='MAIN_TRANSACTION' AND c.direction=:direction
                WHERE t.monthly_budget_id=:budget AND t.direction=:direction
                  AND t.occurred_on>=:start AND t.occurred_on<:end
                GROUP BY c.id,c.name
                """,args,(rs,index)->new RawGroup(rs.getObject("id",Long.class),rs.getString("name"),rs.getBigDecimal("amount")));
    }
    public record RawFixed(Long id,String name,BigDecimal amount,BigDecimal budget) {}
    public List<RawFixed> fixedItems(Long owner,Long budget,YearMonth month) {
        return jdbc.query("""
                SELECT i.id,i.name,i.amount AS budget,COALESCE(SUM(p.amount),0) AS amount
                FROM fixed_budget_items i JOIN monthly_budgets b ON b.id=i.monthly_budget_id AND b.user_id=:owner
                LEFT JOIN fixed_payments p ON p.fixed_budget_item_id=i.id AND p.occurred_on>=:start AND p.occurred_on<:end
                WHERE i.monthly_budget_id=:budget
                GROUP BY i.id,i.name,i.amount
                """,params(owner,budget,month),(rs,index)->new RawFixed(rs.getLong("id"),rs.getString("name"),rs.getBigDecimal("amount"),rs.getBigDecimal("budget")));
    }
}
