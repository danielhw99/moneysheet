package com.danielhw99.paymentmethod;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

@SpringBootTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=false"})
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
            assertThat(migrations().migrate().migrationsExecuted).isEqualTo(1);
            TestPropertyValues.of("spring.datasource.url=" + MYSQL.getJdbcUrl(),
                    "spring.datasource.username=" + MYSQL.getUsername(),
                    "spring.datasource.password=" + MYSQL.getPassword(),
                    "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver").applyTo(context);
        }
    }

    @Autowired com.danielhw99.paymentmethod.service.PaymentMethodService service;
    @Autowired UserRepository users;
    @Autowired PaymentMethodRepository methods;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager manager;

    @Test
    void migrationSeedsEachOwnerAndPreservesLegacyRecordsAndRenamedDefaults() {
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(1L)).extracting(PaymentMethod::getName)
                .containsExactlyInAnyOrder("신용카드", "체크카드", "현금");
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(2L)).hasSize(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE payment_methods_initialized=TRUE", Integer.class))
                .isGreaterThanOrEqualTo(2);
        for (String table : List.of("main_transactions", "money_memos", "fixed_payments")) {
            assertThat(jdbc.queryForObject("SELECT payment_method_id FROM " + table + " WHERE id=1", Long.class)).isNull();
        }
        assertThat(jdbc.queryForObject("SELECT amount FROM main_transactions WHERE id=1", Long.class)).isEqualTo(11000);
        assertThat(jdbc.queryForObject("SELECT amount FROM money_memos WHERE id=1", Long.class)).isEqualTo(15000);
        assertThat(jdbc.queryForObject("SELECT amount FROM fixed_payments WHERE id=1", Long.class)).isEqualTo(100000);
        Long creditId = methods.findByUser_IdAndNameKey(1L, "신용카드").orElseThrow().getId();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            User user = users.findWithLockingById(1L).orElseThrow();
            methods.findById(creditId).orElseThrow().rename("현대 신용카드", "현대 신용카드");
            user.initializePaymentMethods();
        });
        assertThat(migrations().migrate().migrationsExecuted).isZero();
        migrations().validate();
        assertThat(methods.findByUser_IdAndNameKey(1L, "신용카드")).isEmpty();
        assertThat(methods.findByUser_IdAndNameKey(1L, "현대 신용카드").orElseThrow().getId()).isEqualTo(creditId);
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(1L)).hasSize(3);
    }

    @Test
    void userAndDefaultsPersistAtomicallyAndRollbackTogether() {
        TransactionTemplate tx = new TransactionTemplate(manager);
        Long id = tx.execute(status -> {
            User user = user("signup@example.com");
            user.initializePaymentMethods();
            return users.saveAndFlush(user).getId();
        });
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(id)).hasSize(3);
        assertThat(users.findById(id).orElseThrow().isPaymentMethodsInitialized()).isTrue();
        tx.executeWithoutResult(status -> {
            User user = user("rollback@example.com");
            user.initializePaymentMethods();
            users.saveAndFlush(user);
            status.setRollbackOnly();
        });
        assertThat(users.findByEmailKey("rollback@example.com")).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_methods WHERE user_id=?", Integer.class, id)).isEqualTo(3);
        jdbc.update("DELETE FROM users WHERE id=?", id);
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(id)).isEmpty();
        assertThat(methods.findByUser_IdOrderByNameAscIdAsc(2L)).hasSize(3);
    }

    @Test
    void recordMappingsRoundTripAndDatabaseRejectsDuplicateAndInvalidReferences() {
        Long methodId = methods.findByUser_IdAndNameKey(2L, "현금").orElseThrow().getId();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            PaymentMethod method = methods.findByUser_IdAndNameKey(1L, "현금").orElseThrow();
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
        assertThat(methods.findByUser_IdAndNameKey(userId, "my card")).isPresent();
    }

    @Test
    void apiRenamesDefaultKeepsIdentityAndRejectsDuplicateAndForeignIds() {
        User owner = user("management@example.com");
        owner.initializePaymentMethods();
        Long userId = users.saveAndFlush(owner).getId();
        Long creditId = methods.findByUser_IdAndNameKey(userId, "신용카드").orElseThrow().getId();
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

    private User user(String email) {
        return new User(email, email, email, "hash", "v1", LocalDateTime.now());
    }
}
