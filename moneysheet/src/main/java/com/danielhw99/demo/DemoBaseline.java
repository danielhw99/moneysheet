package com.danielhw99.demo;

import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.service.FinancialRecords;
import jakarta.persistence.EntityManager;
import java.sql.Types;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class DemoBaseline {
    private static final int VERSION = 1;
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    // Only these financial tables and columns may be captured or restored.
    private static final Map<String, List<String>> TABLES = tables();
    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final EntityManager em;

    public DemoBaseline(JdbcTemplate jdbc, JsonMapper json, EntityManager em) {
        this.jdbc = jdbc; this.json = json; this.em = em;
    }

    public record Snapshot(long userId, int version, Map<String, List<Map<String, String>>> tables) {
        @Override public String toString() { return "Snapshot[REDACTED]"; }
    }

    private static Map<String, List<String>> tables() {
        var tables = new LinkedHashMap<String, List<String>>();
        tables.put("categories", List.of("id","user_id","scope","direction","name","name_key","created_at","updated_at"));
        tables.put("payment_methods", List.of("id","user_id","name","name_key","created_at","updated_at","direction"));
        tables.put("monthly_budgets", List.of("id","user_id","month_start","setup_status","living_budget_weekday","living_budget_saturday","living_budget_sunday","created_at","updated_at","living_budget_payment_mode","living_budget_start_date"));
        tables.put("fixed_budget_items", List.of("id","monthly_budget_id","category_id","name","amount","created_at","updated_at"));
        tables.put("main_transactions", List.of("id","monthly_budget_id","occurred_on","occurred_time","title","amount","direction","category_id","created_at","updated_at","payment_method_id"));
        tables.put("money_memos", List.of("id","monthly_budget_id","occurred_on","occurred_time","title","amount","direction","completed_on","created_at","updated_at","payment_method_id"));
        tables.put("monthly_cash_flows", List.of("id","monthly_budget_id","occurred_on","occurred_time","title","amount","kind","created_at","updated_at","payment_method_id"));
        tables.put("fixed_payments", List.of("id","fixed_budget_item_id","occurred_on","occurred_time","title","amount","created_at","updated_at","payment_method_id"));
        tables.put("daily_balance_checks", List.of("id","user_id","balance_date","actual_balance","locked","created_at","updated_at"));
        return java.util.Collections.unmodifiableMap(tables);
    }

    public boolean exists(long owner) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM demo_account_baseline WHERE user_id=?)", Boolean.class, owner));
    }

    // Caller has authorized and locked the owner. The baseline is never refreshed by restore.
    public void capture(long owner) {
        em.flush();
        var data = new LinkedHashMap<String, List<Map<String, String>>>();
        for (var table : TABLES.entrySet()) {
            String name = table.getKey();
            String columns = table.getValue().stream().map(c -> "c." + c).collect(java.util.stream.Collectors.joining(","));
            String scope;
            if (table.getValue().contains("user_id")) scope = " FROM " + name + " c WHERE c.user_id=?";
            else if (name.equals("fixed_payments")) scope = " FROM fixed_payments c JOIN fixed_budget_items i ON i.id=c.fixed_budget_item_id JOIN monthly_budgets b ON b.id=i.monthly_budget_id WHERE b.user_id=?";
            else scope = " FROM " + name + " c JOIN monthly_budgets b ON b.id=c.monthly_budget_id WHERE b.user_id=?";
            data.put(name, jdbc.query("SELECT " + columns + scope + " ORDER BY c.id", (rs, index) -> {
                var row = new LinkedHashMap<String, String>();
                for (int i = 0; i < table.getValue().size(); i++) {
                    int type = rs.getMetaData().getColumnType(i + 1);
                    String value = type == Types.BIT || type == Types.BOOLEAN
                            ? (rs.getBoolean(i + 1) ? "1" : "0") : rs.getString(i + 1);
                    row.put(table.getValue().get(i), rs.wasNull() ? null : value);
                }
                return row;
            }, owner));
        }
        var snapshot = new Snapshot(owner, VERSION, data);
        validate(snapshot, owner);
        String payload = json.writeValueAsString(snapshot);
        if (payload.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new ApiException(ErrorCode.VALIDATION);
        jdbc.update("""
                INSERT INTO demo_account_baseline(user_id,schema_version,payload,captured_at)
                VALUES (?,1,?,UTC_TIMESTAMP(6))
                ON DUPLICATE KEY UPDATE payload=VALUES(payload),captured_at=VALUES(captured_at)
                """, owner, payload);
        // MySQL normalizes JSON formatting; enforce the same representation restore reads.
        String stored = jdbc.queryForObject("SELECT payload FROM demo_account_baseline WHERE user_id=?",
                String.class, owner);
        if (stored.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new ApiException(ErrorCode.VALIDATION);
    }

    public void restore(long owner) {
        String payload = jdbc.query("SELECT payload FROM demo_account_baseline WHERE user_id=? AND schema_version=1",
                (rs, i) -> rs.getString(1), owner).stream().findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.CONFLICT));
        Snapshot snapshot;
        try {
            if (payload.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES) throw invalid();
            snapshot = json.readValue(payload, Snapshot.class);
            validate(snapshot, owner);
        } catch (RuntimeException invalid) { throw invalid(); }
        em.flush();
        FinancialRecords.clear(em, owner);
        jdbc.update("DELETE FROM categories WHERE user_id=?", owner);
        jdbc.update("DELETE FROM payment_methods WHERE user_id=?", owner);
        for (var table : TABLES.entrySet()) {
            String query = "INSERT INTO " + table.getKey() + "(" + String.join(",", table.getValue()) + ") VALUES ("
                    + String.join(",", java.util.Collections.nCopies(table.getValue().size(), "?")) + ")";
            for (var row : snapshot.tables().get(table.getKey()))
                jdbc.update(query, table.getValue().stream().map(column -> column.equals("locked") ? (Object) Boolean.valueOf("1".equals(row.get(column))) : row.get(column)).toArray());
        }
    }

    private static ApiException invalid() { return new ApiException(ErrorCode.CONFLICT); }

    private static void validate(Snapshot snapshot, long owner) {
        if (snapshot == null || snapshot.userId() != owner || snapshot.version() != VERSION
                || snapshot.tables() == null || !snapshot.tables().keySet().equals(TABLES.keySet())) throw invalid();
        var ids = new LinkedHashMap<String, Set<String>>();
        for (var table : TABLES.entrySet()) {
            var seen = new HashSet<String>();
            var rows = snapshot.tables().get(table.getKey());
            if (rows == null) throw invalid();
            for (var row : rows) {
                if (row == null || !row.keySet().equals(new HashSet<>(table.getValue()))) throw invalid();
                String id = row.get("id");
                if (id == null || !id.matches("[1-9][0-9]{0,18}") || !seen.add(id)) throw invalid();
                if (row.containsKey("user_id") && !Long.toString(owner).equals(row.get("user_id"))) throw invalid();
            }
            ids.put(table.getKey(), seen);
        }
        for (var rows : snapshot.tables().values()) for (var row : rows) {
            reference(row,"monthly_budget_id",ids.get("monthly_budgets"));
            reference(row,"fixed_budget_item_id",ids.get("fixed_budget_items"));
            reference(row,"category_id",ids.get("categories"));
            reference(row,"payment_method_id",ids.get("payment_methods"));
        }
    }

    private static void reference(Map<String,String> row, String key, Set<String> ids) {
        if (row.get(key) != null && !ids.contains(row.get(key))) throw invalid();
    }
}
