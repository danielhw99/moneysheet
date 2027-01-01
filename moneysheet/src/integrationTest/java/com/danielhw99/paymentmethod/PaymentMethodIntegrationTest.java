package com.danielhw99.paymentmethod;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.List;

import com.danielhw99.memo.entity.MoneyMemo;
import com.danielhw99.payment.entity.FixedPayment;
import com.danielhw99.paymentmethod.entity.PaymentMethod;
import com.danielhw99.paymentmethod.repository.PaymentMethodRepository;
import com.danielhw99.transaction.entity.MainTransaction;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@SpringBootTest(properties = {"moneysheet.payment-methods.required=true", "spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=false"})
@ContextConfiguration(initializers = PaymentMethodIntegrationTest.Database.class)
class PaymentMethodIntegrationTest {
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("payment_methods_test")
            .withCreateContainerCmdModifier(command -> command.getHostConfig().withPortBindings(
                    new com.github.dockerjava.api.model.PortBinding(
                            com.github.dockerjava.api.model.Ports.Binding.bindIp("127.0.0.1"),
                            com.github.dockerjava.api.model.ExposedPort.tcp(3306))));

    static Flyway migrations() {
        return Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .cleanDisabled(true).createSchemas(false).baselineOnMigrate(false).load();
    }

    static class Database implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override
        public void initialize(ConfigurableApplicationContext context) {
            MYSQL.start();
            Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                    .target("14").load().migrate();
            try (var connection = DriverManager.getConnection(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
                    var sql = connection.createStatement()) {
                sql.executeUpdate("INSERT INTO users(id,email,email_key,nickname,password_hash,privacy_policy_version,privacy_agreed_at,created_at,updated_at) VALUES (1,'legacy@example.com','legacy@example.com','Legacy','hash','v1',NOW(6),NOW(6),NOW(6)),(2,'other@example.com','other@example.com','Other','hash','v1',NOW(6),NOW(6),NOW(6))");
                sql.executeUpdate("INSERT INTO monthly_budgets(id,user_id,month_start,food_start_date,setup_status,food_weekday,food_saturday,food_sunday,created_at,updated_at) VALUES (1,1,'2026-12-01','2026-12-01','READY',11000,15000,10000,NOW(6),NOW(6))");
                sql.executeUpdate("INSERT INTO fixed_budget_items(id,monthly_budget_id,name,amount,created_at,updated_at) VALUES(1,1,'Rent',500000,NOW(6),NOW(6))");
                sql.executeUpdate("INSERT INTO main_transactions(id,monthly_budget_id,occurred_on,occurred_time,title,amount,direction,created_at,updated_at) VALUES(1,1,'2026-12-02','12:30','Lunch',11000,'EXPENSE',NOW(6),NOW(6))");
                sql.executeUpdate("INSERT INTO money_memos(id,monthly_budget_id,occurred_on,occurred_time,title,amount,direction,created_at,updated_at) VALUES(1,1,'2026-12-02','12:30','Settlement',15000,'EXPENSE',NOW(6),NOW(6))");
                sql.executeUpdate("INSERT INTO fixed_payments(id,fixed_budget_item_id,occurred_on,occurred_time,title,amount,created_at,updated_at) VALUES(1,1,'2026-12-02','12:30','Rent payment',100000,NOW(6),NOW(6))");
            } catch (java.sql.SQLException error) {
                throw new IllegalStateException("Could not prepare isolated V14 fixtures", error);
            }
            assertThat(migrations().migrate().migrationsExecuted).isEqualTo(11);
            TestPropertyValues.of("spring.datasource.url=" + MYSQL.getJdbcUrl(),
                    "spring.datasource.username=" + MYSQL.getUsername(),
                    "spring.datasource.password=" + MYSQL.getPassword(),
                    "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver").applyTo(context);
        }
    }

    @Autowired com.danielhw99.paymentmethod.service.PaymentMethodService service;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired com.danielhw99.summary.service.SummaryService summaries;
    @Autowired UserRepository users;
    @Autowired PaymentMethodRepository methods;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager manager;

    @Test
    void migrationSeedsEachOwnerAndPreservesLegacyRecordsAndRenamedDefaults() {
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(1L)).extracting(PaymentMethod::getName)
                .containsExactlyInAnyOrder("신용카드", "체크카드", "현금", "체크카드", "계좌이체", "현금");
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(2L)).hasSize(6);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE payment_methods_initialized=TRUE", Integer.class))
                .isGreaterThanOrEqualTo(2);
        for (String table : List.of("main_transactions", "money_memos", "fixed_payments")) {
            assertThat(jdbc.queryForObject("SELECT payment_method_id FROM " + table + " WHERE id=1", Long.class)).isNull();
        }
        assertThat(jdbc.queryForObject("SELECT amount FROM main_transactions WHERE id=1", Long.class)).isEqualTo(11000);
        assertThat(jdbc.queryForObject("SELECT amount FROM money_memos WHERE id=1", Long.class)).isEqualTo(15000);
        assertThat(jdbc.queryForObject("SELECT amount FROM fixed_payments WHERE id=1", Long.class)).isEqualTo(100000);
        Long creditId = methods.findByUser_IdAndDirectionAndNameKey(1L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "신용카드").orElseThrow().getId();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            User user = users.findWithLockingById(1L).orElseThrow();
            methods.findById(creditId).orElseThrow().rename("현대 신용카드", "현대 신용카드");
            user.initializePaymentMethods();
        });
        assertThat(migrations().migrate().migrationsExecuted).isZero();
        migrations().validate();
        assertThat(methods.findByUser_IdAndDirectionAndNameKey(1L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "신용카드")).isEmpty();
        assertThat(methods.findByUser_IdAndDirectionAndNameKey(1L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "현대 신용카드").orElseThrow().getId()).isEqualTo(creditId);
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(1L)).hasSize(6);
    }

    @Test
    void userAndDefaultsPersistAtomicallyAndRollbackTogether() {
        TransactionTemplate tx = new TransactionTemplate(manager);
        Long id = tx.execute(status -> {
            User user = user("signup@example.com");
            user.initializePaymentMethods();
            return users.saveAndFlush(user).getId();
        });
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(id)).hasSize(6);
        assertThat(users.findById(id).orElseThrow().isPaymentMethodsInitialized()).isTrue();
        tx.executeWithoutResult(status -> {
            User user = user("rollback@example.com");
            user.initializePaymentMethods();
            users.saveAndFlush(user);
            status.setRollbackOnly();
        });
        assertThat(users.findByEmailKey("rollback@example.com")).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_methods WHERE user_id=?", Integer.class, id)).isEqualTo(6);
        jdbc.update("DELETE FROM users WHERE id=?", id);
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(id)).isEmpty();
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(2L)).hasSize(6);
    }

    @Test
    void recordMappingsRoundTripAndDatabaseRejectsDuplicateAndInvalidReferences() {
        Long methodId = methods.findByUser_IdAndDirectionAndNameKey(2L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "현금").orElseThrow().getId();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            PaymentMethod method = methods.findByUser_IdAndDirectionAndNameKey(1L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "현금").orElseThrow();
            em.find(MainTransaction.class, 1L).setPaymentMethod(method);
            em.find(MoneyMemo.class, 1L).setPaymentMethod(method);
            em.find(FixedPayment.class, 1L).setPaymentMethod(method);
            em.flush();
            em.clear();
            assertThat(em.find(MainTransaction.class, 1L).getPaymentMethod().getId()).isEqualTo(method.getId());
            assertThat(em.find(MoneyMemo.class, 1L).getPaymentMethod().getId()).isEqualTo(method.getId());
            assertThat(em.find(FixedPayment.class, 1L).getPaymentMethod().getId()).isEqualTo(method.getId());
            status.setRollbackOnly();
        });
        assertThatThrownBy(() -> jdbc.update("INSERT INTO payment_methods(user_id,name,name_key,created_at,updated_at) VALUES(2,'Duplicate','현금',NOW(6),NOW(6))"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE main_transactions SET payment_method_id=9223372036854775807 WHERE id=1"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(methods.findById(methodId)).isPresent();
    }

    @Test
    void concurrentCreatesReuseOneCommittedId() throws Exception {
        User owner = user("concurrent-create@example.com");
        owner.initializePaymentMethods();
        Long userId = users.saveAndFlush(owner).getId();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                return service.createOrReuse(userId, " My Card ");
            });
            var second = executor.submit(() -> {
                start.await();
                return service.createOrReuse(userId, "MY CARD");
            });
            start.countDown();
            assertThat(first.get(30, java.util.concurrent.TimeUnit.SECONDS).id())
                    .isEqualTo(second.get(30, java.util.concurrent.TimeUnit.SECONDS).id());
        }
        assertThat(service.list(userId)).hasSize(4);
        assertThat(methods.findByUser_IdAndDirectionAndNameKey(userId, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "my card")).isPresent();
    }

    @Test
    void apiRenamesDefaultKeepsIdentityAndRejectsDuplicateAndForeignIds() {
        User owner = user("management@example.com");
        owner.initializePaymentMethods();
        Long userId = users.saveAndFlush(owner).getId();
        Long creditId = methods.findByUser_IdAndDirectionAndNameKey(userId, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "신용카드").orElseThrow().getId();
        assertThat(service.update(userId, creditId, " Personal Card ").id().value()).isEqualTo(creditId);
        assertThat(service.createOrReuse(userId, "PERSONAL CARD").id().value()).isEqualTo(creditId);
        assertThatThrownBy(() -> service.update(userId, creditId, "현금"))
                .isInstanceOf(com.danielhw99.common.error.ApiException.class)
                .extracting("errorCode").isEqualTo(com.danielhw99.common.error.ErrorCode.CONFLICT);
        assertThat(methods.findById(creditId).orElseThrow().getName()).isEqualTo("Personal Card");
        assertThatThrownBy(() -> service.update(2L, creditId, "Foreign"))
                .isInstanceOf(com.danielhw99.common.error.ApiException.class)
                .extracting("errorCode").isEqualTo(com.danielhw99.common.error.ErrorCode.NOT_FOUND);
        assertThatThrownBy(() -> service.update(userId, Long.MAX_VALUE, "Missing"))
                .isInstanceOf(com.danielhw99.common.error.ApiException.class)
                .extracting("errorCode").isEqualTo(com.danielhw99.common.error.ErrorCode.NOT_FOUND);
        var ownNames = service.list(userId).stream().map(value -> value.name()).toList();
        assertThat(ownNames).containsExactly("Personal Card", "체크카드", "현금");
        assertThat(service.list(2L)).extracting(value -> value.id().value()).doesNotContain(creditId);
    }

    @Test
    void concurrentRenamesToSameNameKeepOneWinnerAndTheLosersOriginal() throws Exception {
        Long raceUserId = users.saveAndFlush(user("rename-race@example.com")).getId();
        Long firstId = service.createOrReuse(raceUserId, "First").id().value();
        Long secondId = service.createOrReuse(raceUserId, "Second").id().value();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> renameResult(start, raceUserId, firstId));
            var second = executor.submit(() -> renameResult(start, raceUserId, secondId));
            start.countDown();
            assertThat(List.of(first.get(30, java.util.concurrent.TimeUnit.SECONDS),
                    second.get(30, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("saved", "conflict");
        }
        assertThat(service.list(raceUserId)).filteredOn(value -> value.name().equals("Shared")).hasSize(1);
        assertThat(service.list(raceUserId)).filteredOn(value -> List.of("First", "Second").contains(value.name())).hasSize(1);
    }

    private String renameResult(java.util.concurrent.CountDownLatch start, Long userId, Long id) throws InterruptedException {
        start.await();
        try {
            service.update(userId, id, "Shared");
            return "saved";
        } catch (com.danielhw99.common.error.ApiException error) {
            assertThat(error.getErrorCode()).isEqualTo(com.danielhw99.common.error.ErrorCode.CONFLICT);
            return "conflict";
        }
    }

    private static final String RECORDS = "/api/v1/months/2026-12";

    @Test
    void strictTransactionAndPaymentWritesRequireOwnedSelectionForBothDirections() throws Exception {
        var fixture = recordFixture("required");
        Long foreignId = methods.findByUser_IdAndDirectionAndNameKey(2L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "현금").orElseThrow().getId();
        for (String direction : List.of("expense", "income")) {
            Long selectedMethod = methods.findByUser_IdAndDirectionAndNameKey(fixture.ownerId(),
                    com.danielhw99.paymentmethod.api.PaymentMethodDirection.fromValue(direction), "현금").orElseThrow().getId();
            for (String selection : List.of("", ",\"paymentMethodId\":null")) {
                mvc.perform(post(RECORDS + "/transactions").session(fixture.session()).with(csrf())
                        .contentType("application/json").content(transactionBody(direction, selection)))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.fieldErrors[0].field").value("paymentMethodId"));
            }
            mvc.perform(post(RECORDS + "/transactions").session(fixture.session()).with(csrf())
                    .contentType("application/json").content(transactionBody(direction, selected(selectedMethod))))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.paymentMethodId").value(selectedMethod.toString()));
        }
        for (Long id : List.of(foreignId, Long.MAX_VALUE)) {
            mvc.perform(post(RECORDS + "/transactions").session(fixture.session()).with(csrf())
                    .contentType("application/json").content(transactionBody("expense", selected(id))))
                    .andExpect(status().isNotFound());
            mvc.perform(post(RECORDS + "/fixed-payments").session(fixture.session()).with(csrf())
                    .contentType("application/json").content(paymentBody(fixture.itemId(), selected(id))))
                    .andExpect(status().isNotFound());
        }
        for (String selection : List.of("", ",\"paymentMethodId\":null")) {
            mvc.perform(post(RECORDS + "/fixed-payments").session(fixture.session()).with(csrf())
                    .contentType("application/json").content(paymentBody(fixture.itemId(), selection)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("paymentMethodId"));
        }
        mvc.perform(post(RECORDS + "/fixed-payments").session(fixture.session()).with(csrf())
                .contentType("application/json").content(paymentBody(fixture.itemId(), selected(fixture.methodId()))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.paymentMethodId").value(fixture.methodId().toString()));
        mvc.perform(get(RECORDS + "/transactions").session(fixture.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows.length()").value(2))
                .andExpect(jsonPath("$.rows[0].paymentMethodId").isNotEmpty());
        mvc.perform(get(RECORDS + "/fixed-payments").session(fixture.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows[0].paymentMethodId").value(fixture.methodId().toString()));
    }

    @Test
    void legacyNullReadsRequireSelectionOnEditAndSummaryAmountsStayTheSame() throws Exception {
        var fixture = recordFixture("legacy-edit");
        var ids = seedLegacyRecords(fixture);
        var before = summaries.daily(fixture.ownerId(), java.time.LocalDate.of(2026, 12, 2));
        var monthlyBefore = summaries.monthly(fixture.ownerId(), java.time.YearMonth.of(2026, 12));
        for (String kind : List.of("transactions", "memos", "fixed-payments")) {
            mvc.perform(get(RECORDS + "/" + kind + "/" + ids.get(kind)).session(fixture.session()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.paymentMethodId").hasJsonPath())
                    .andExpect(jsonPath("$.paymentMethodId").value(org.hamcrest.Matchers.nullValue()));
        }
        mvc.perform(put(RECORDS + "/transactions/" + ids.get("transactions")).session(fixture.session()).with(csrf())
                .contentType("application/json").content(transactionBody("expense", "")))
                .andExpect(status().isBadRequest());
        mvc.perform(put(RECORDS + "/fixed-payments/" + ids.get("fixed-payments")).session(fixture.session()).with(csrf())
                .contentType("application/json").content(paymentBody(fixture.itemId(), "")))
                .andExpect(status().isBadRequest());
        mvc.perform(put(RECORDS + "/transactions/" + ids.get("transactions")).session(fixture.session()).with(csrf())
                .contentType("application/json").content(transactionBody("expense", selected(fixture.methodId()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.paymentMethodId").value(fixture.methodId().toString()));
        mvc.perform(put(RECORDS + "/fixed-payments/" + ids.get("fixed-payments")).session(fixture.session()).with(csrf())
                .contentType("application/json").content(paymentBody(fixture.itemId(), selected(fixture.methodId()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.paymentMethodId").value(fixture.methodId().toString()));
        mvc.perform(put(RECORDS + "/memos/" + ids.get("memos")).session(fixture.session()).with(csrf())
                .contentType("application/json").content(memoBody(selected(fixture.methodId()))))
                .andExpect(status().isOk());
        var after = summaries.daily(fixture.ownerId(), java.time.LocalDate.of(2026, 12, 2));
        assertThat(after.mainBalance()).isEqualTo(before.mainBalance());
        assertThat(after.freeBalance()).isEqualTo(before.freeBalance());
        assertThat(summaries.monthly(fixture.ownerId(), java.time.YearMonth.of(2026, 12))).isEqualTo(monthlyBefore);
        mvc.perform(get("/api/v2/summaries/daily").param("date", "2026-12-02").session(fixture.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactions[0].paymentMethodId").value(fixture.methodId().toString()))
                .andExpect(jsonPath("$.activeMemos[0].paymentMethodId").value(fixture.methodId().toString()))
                .andExpect(jsonPath("$.payments[0].record.paymentMethodId").value(fixture.methodId().toString()));
    }

    @Test
    void memoSelectionIsOptionalClearsOnOmissionAndCompletionPreservesIt() throws Exception {
        var fixture = recordFixture("memo-selection");
        Long foreignId = methods.findByUser_IdAndDirectionAndNameKey(2L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "현금").orElseThrow().getId();
        mvc.perform(post(RECORDS + "/memos").session(fixture.session()).with(csrf())
                .contentType("application/json").content(memoBody(selected(foreignId))))
                .andExpect(status().isNotFound());
        mvc.perform(post(RECORDS + "/memos").session(fixture.session()).with(csrf())
                .contentType("application/json").content(memoBody("")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.paymentMethodId").value(org.hamcrest.Matchers.nullValue()));
        Long id = jdbc.queryForObject("SELECT id FROM money_memos WHERE monthly_budget_id=?", Long.class, fixture.budgetId());
        mvc.perform(put(RECORDS + "/memos/" + id).session(fixture.session()).with(csrf())
                .contentType("application/json").content(memoBody(selected(fixture.methodId()))))
                .andExpect(status().isOk());
        mvc.perform(put(RECORDS + "/memos/" + id + "/completion").session(fixture.session()).with(csrf())
                .contentType("application/json").content("{\"completedOn\":\"2026-12-03\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.paymentMethodId").value(fixture.methodId().toString()));
        mvc.perform(delete(RECORDS + "/memos/" + id + "/completion").session(fixture.session()).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.paymentMethodId").value(fixture.methodId().toString()));
        for (String selection : List.of("", ",\"paymentMethodId\":null")) {
            mvc.perform(put(RECORDS + "/memos/" + id).session(fixture.session()).with(csrf())
                    .contentType("application/json").content(memoBody(selected(fixture.methodId()))))
                    .andExpect(status().isOk());
            mvc.perform(put(RECORDS + "/memos/" + id).session(fixture.session()).with(csrf())
                    .contentType("application/json").content(memoBody(selection)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.paymentMethodId").value(org.hamcrest.Matchers.nullValue()));
        }
        mvc.perform(get(RECORDS + "/memos").param("date", "2026-12-02").session(fixture.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows[0].paymentMethodId").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void deletingLegacyRecordsNeverRequiresBackfillingASelection() throws Exception {
        var fixture = recordFixture("legacy-delete");
        var ids = seedLegacyRecords(fixture);
        for (String kind : List.of("transactions", "memos", "fixed-payments")) {
            mvc.perform(delete(RECORDS + "/" + kind + "/" + ids.get(kind)).session(fixture.session()).with(csrf()))
                    .andExpect(status().isNoContent());
        }
    }

    @Test
    void deletingUsedDefaultClearsOnlyReferencesAndKeepsRecordsAndBalances() throws Exception {
        var fixture = recordFixture("method-delete-used");
        var ids = seedLegacyRecords(fixture);
        for (String table : List.of("main_transactions", "money_memos", "fixed_payments")) {
            String kind = table.equals("main_transactions") ? "transactions"
                    : table.equals("money_memos") ? "memos" : "fixed-payments";
            jdbc.update("UPDATE " + table + " SET payment_method_id=? WHERE id=?", fixture.methodId(), ids.get(kind));
        }
        var before = summaries.daily(fixture.ownerId(), java.time.LocalDate.of(2026, 12, 2));
        var monthlyBefore = summaries.monthly(fixture.ownerId(), java.time.YearMonth.of(2026, 12));
        var snapshots = new java.util.HashMap<String, java.util.Map<String, Object>>();
        var tables = java.util.Map.of("transactions", "main_transactions", "memos", "money_memos", "fixed-payments", "fixed_payments");
        tables.forEach((kind, table) -> snapshots.put(kind, jdbc.queryForMap(
                "SELECT id, title, amount, occurred_on, occurred_time, created_at, updated_at FROM " + table + " WHERE id=?", ids.get(kind))));
        mvc.perform(delete("/api/v1/payment-methods/" + fixture.methodId()).session(fixture.session()).with(csrf()))
                .andExpect(status().isNoContent()).andExpect(header().string("Cache-Control", "no-store"));
        assertThat(methods.findById(fixture.methodId())).isEmpty();
        for (var entry : tables.entrySet()) {
            assertThat(jdbc.queryForMap("SELECT id, title, amount, occurred_on, occurred_time, created_at, updated_at FROM "
                    + entry.getValue() + " WHERE id=?", ids.get(entry.getKey()))).isEqualTo(snapshots.get(entry.getKey()));
            assertThat(jdbc.queryForObject("SELECT payment_method_id FROM " + entry.getValue() + " WHERE id=?", Long.class, ids.get(entry.getKey())))
                    .isNull();
            mvc.perform(get(RECORDS + "/" + entry.getKey() + "/" + ids.get(entry.getKey())).session(fixture.session()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.paymentMethodId").value(org.hamcrest.Matchers.nullValue()));
        }
        var after = summaries.daily(fixture.ownerId(), java.time.LocalDate.of(2026, 12, 2));
        assertThat(after.mainBalance()).isEqualTo(before.mainBalance());
        assertThat(after.freeBalance()).isEqualTo(before.freeBalance());
        assertThat(summaries.monthly(fixture.ownerId(), java.time.YearMonth.of(2026, 12))).isEqualTo(monthlyBefore);
        for (String selection : List.of("", ",\"paymentMethodId\":null")) {
            mvc.perform(put(RECORDS + "/transactions/" + ids.get("transactions")).session(fixture.session()).with(csrf())
                    .contentType("application/json").content(transactionBody("expense", selection)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("paymentMethodId"));
            mvc.perform(put(RECORDS + "/fixed-payments/" + ids.get("fixed-payments")).session(fixture.session()).with(csrf())
                    .contentType("application/json").content(paymentBody(fixture.itemId(), selection)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("paymentMethodId"));
        }
        mvc.perform(put(RECORDS + "/memos/" + ids.get("memos")).session(fixture.session()).with(csrf())
                .contentType("application/json").content(memoBody("")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.paymentMethodId").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(delete("/api/v1/payment-methods/" + fixture.methodId()).session(fixture.session()).with(csrf()))
                .andExpect(status().isNotFound());
        for (var method : service.list(fixture.ownerId())) service.delete(fixture.ownerId(), method.id().value());
        mvc.perform(get("/api/v1/payment-methods").param("direction", "expense").session(fixture.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        assertThat(service.list(fixture.ownerId())).isEmpty();
        assertThat(users.findById(fixture.ownerId()).orElseThrow().isPaymentMethodsInitialized()).isTrue();
        assertThat(jdbc.queryForList("SELECT DELETE_RULE FROM information_schema.REFERENTIAL_CONSTRAINTS WHERE CONSTRAINT_SCHEMA=DATABASE() AND CONSTRAINT_NAME IN ('fk_transactions_payment_method_set_null','fk_memos_payment_method_set_null','fk_payments_payment_method_set_null')", String.class))
                .containsExactlyInAnyOrder("SET NULL", "SET NULL", "SET NULL");
        assertThat(jdbc.queryForList("SELECT DISTINCT INDEX_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND INDEX_NAME IN ('ix_transactions_payment_method','ix_memos_payment_method','ix_payments_payment_method')", String.class))
                .containsExactlyInAnyOrder("ix_transactions_payment_method", "ix_memos_payment_method", "ix_payments_payment_method");
    }

    @Test
    void deletingUnusedCustomMethodRejectsForeignMissingAndRepeatedIds() throws Exception {
        var fixture = recordFixture("method-delete-unused");
        Long id = service.createOrReuse(fixture.ownerId(), "Custom removable").id().value();
        assertThatThrownBy(() -> service.delete(2L, id))
                .isInstanceOf(com.danielhw99.common.error.ApiException.class)
                .extracting("errorCode").isEqualTo(com.danielhw99.common.error.ErrorCode.NOT_FOUND);
        assertThat(methods.findById(id)).isPresent();
        mvc.perform(delete("/api/v1/payment-methods/" + Long.MAX_VALUE).session(fixture.session()).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/payment-methods/" + id).session(fixture.session()).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/payment-methods/" + id).session(fixture.session()).with(csrf()))
                .andExpect(status().isNotFound());
        assertThat(service.list(fixture.ownerId())).hasSize(3);
    }

    private record RecordFixture(Long ownerId, Long budgetId, Long itemId, Long methodId,
            org.springframework.mock.web.MockHttpSession session) {}

    private RecordFixture recordFixture(String suffix) {
        User owner = user(suffix + "@example.com");
        owner.initializePaymentMethods();
        users.saveAndFlush(owner);
        jdbc.update("INSERT INTO monthly_budgets(user_id,month_start,living_budget_start_date,setup_status,living_budget_weekday,living_budget_saturday,living_budget_sunday,created_at,updated_at) VALUES(?,'2026-12-01','2026-12-01','READY',11000,15000,10000,NOW(6),NOW(6))", owner.getId());
        Long budget = jdbc.queryForObject("SELECT id FROM monthly_budgets WHERE user_id=?", Long.class, owner.getId());
        jdbc.update("INSERT INTO fixed_budget_items(monthly_budget_id,name,amount,created_at,updated_at) VALUES(?,'Rent',100000,NOW(6),NOW(6))", budget);
        Long item = jdbc.queryForObject("SELECT id FROM fixed_budget_items WHERE monthly_budget_id=?", Long.class, budget);
        Long method = methods.findByUser_IdAndDirectionAndNameKey(owner.getId(), com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "현금").orElseThrow().getId();
        var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        context.setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(
                com.danielhw99.auth.security.AuthPrincipal.from(owner), null, List.of()));
        var session = new org.springframework.mock.web.MockHttpSession();
        session.setAttribute(org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        session.setAttribute(com.danielhw99.auth.security.SessionExpiryFilter.LOGIN_AT, java.time.Instant.now());
        session.setAttribute(com.danielhw99.auth.security.SessionExpiryFilter.LAST_SEEN, java.time.Instant.now());
        return new RecordFixture(owner.getId(), budget, item, method, session);
    }

    private java.util.Map<String, Long> seedLegacyRecords(RecordFixture fixture) {
        jdbc.update("INSERT INTO main_transactions(monthly_budget_id,occurred_on,occurred_time,title,amount,direction,created_at,updated_at) VALUES(?,'2026-12-02','12:30','Legacy',100,'EXPENSE',NOW(6),NOW(6))", fixture.budgetId());
        jdbc.update("INSERT INTO money_memos(monthly_budget_id,occurred_on,occurred_time,title,amount,direction,created_at,updated_at) VALUES(?,'2026-12-02','12:30','Legacy',100,'EXPENSE',NOW(6),NOW(6))", fixture.budgetId());
        jdbc.update("INSERT INTO fixed_payments(fixed_budget_item_id,occurred_on,occurred_time,title,amount,created_at,updated_at) VALUES(?,'2026-12-02','12:30','Legacy',100,NOW(6),NOW(6))", fixture.itemId());
        return java.util.Map.of(
                "transactions", jdbc.queryForObject("SELECT id FROM main_transactions WHERE monthly_budget_id=?", Long.class, fixture.budgetId()),
                "memos", jdbc.queryForObject("SELECT id FROM money_memos WHERE monthly_budget_id=?", Long.class, fixture.budgetId()),
                "fixed-payments", jdbc.queryForObject("SELECT id FROM fixed_payments WHERE fixed_budget_item_id=?", Long.class, fixture.itemId()));
    }

    private String selected(Long id) { return ",\"paymentMethodId\":\"" + id + "\""; }

    private String transactionBody(String direction, String selection) {
        return "{\"date\":\"2026-12-02\",\"time\":\"12:30\",\"title\":\"Record\",\"amount\":100,\"direction\":\""
                + direction + "\",\"categoryId\":null" + selection + "}";
    }

    private String memoBody(String selection) {
        return "{\"date\":\"2026-12-02\",\"time\":\"12:30\",\"title\":\"Memo\",\"amount\":100,\"direction\":\"expense\"" + selection + "}";
    }

    private String paymentBody(Long item, String selection) {
        return "{\"date\":\"2026-12-02\",\"time\":\"12:30\",\"title\":\"Payment\",\"amount\":100,\"budgetItemId\":\"" + item + "\"" + selection + "}";
    }

    private User user(String email) {
        return new User(email, email, email, "hash", "v1", LocalDateTime.now());
    }
}
