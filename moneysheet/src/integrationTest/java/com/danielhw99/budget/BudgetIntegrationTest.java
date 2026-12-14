package com.danielhw99.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.danielhw99.budget.api.BudgetDtos;
import com.danielhw99.budget.api.BudgetDtos.LivingBudget;
import com.danielhw99.budget.api.BudgetDtos.ItemInput;
import com.danielhw99.budget.api.BudgetDtos.SetupInput;
import com.danielhw99.budget.api.BudgetDtos.SetupItem;
import com.danielhw99.budget.entity.BudgetSetupStatus;
import com.danielhw99.budget.entity.FixedBudgetItem;
import com.danielhw99.budget.entity.MonthlyBudget;
import com.danielhw99.budget.repository.FixedBudgetItemRepository;
import com.danielhw99.budget.repository.MonthlyBudgetRepository;
import com.danielhw99.budget.service.BudgetService;
import com.danielhw99.category.entity.Category;
import com.danielhw99.category.entity.CategoryDirection;
import com.danielhw99.category.entity.CategoryScope;
import com.danielhw99.category.repository.CategoryRepository;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.payment.entity.FixedPayment;
import com.danielhw99.payment.repository.FixedPaymentRepository;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ContextConfiguration;
import org.testcontainers.mysql.MySQLContainer;

@SpringBootTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=false"})
@ContextConfiguration(initializers = BudgetIntegrationTest.Database.class)
class BudgetIntegrationTest {
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("moneysheet_budget_test")
            .withCreateContainerCmdModifier(command -> command.getHostConfig().withPortBindings(
                    new com.github.dockerjava.api.model.PortBinding(
                            com.github.dockerjava.api.model.Ports.Binding.bindIp("127.0.0.1"),
                            com.github.dockerjava.api.model.ExposedPort.tcp(3306))));

    static class Database implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override public void initialize(ConfigurableApplicationContext context) {
            MYSQL.start();
            Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                    .target("1").cleanDisabled(true).createSchemas(false).baselineOnMigrate(false).load().migrate();
            // Seed the old special type BEFORE V2, keeping a real payment reference.
            try (var connection = java.sql.DriverManager.getConnection(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
                 var statement = connection.createStatement()) {
                statement.executeUpdate("INSERT INTO users VALUES (900001, 'legacy@example.com', 'legacy@example.com', 'Legacy', 'hash', 'v1', NOW(), NOW(), NOW())");
                statement.executeUpdate("INSERT INTO categories VALUES (900001, 900001, 'FIXED_BUDGET', 'NONE', 'Pocket', 'pocket', NOW(), NOW())");
                statement.executeUpdate("INSERT INTO monthly_budgets VALUES (900001, 900001, '2020-01-01', 'READY', 11000, 15000, 10000, NOW(), NOW())");
                statement.executeUpdate("INSERT INTO fixed_budget_items (id, monthly_budget_id, category_id, kind, name, amount, created_at, updated_at) VALUES (900001, 900001, 900001, 'FREE_ALLOWANCE', '고정여유비', 50000, NOW(), NOW()), (900002, 900001, 900001, 'FIXED_EXPENSE', 'Rent', 100000, NOW(), NOW())");
                statement.executeUpdate("INSERT INTO fixed_payments VALUES (900001, 900001, '2020-01-02', '12:00:00', 'legacy payment', 20000, NOW(), NOW())");
            } catch (java.sql.SQLException error) { throw new IllegalStateException("Cannot seed legacy migration fixture", error); }
            var flyway = Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                    .cleanDisabled(true).createSchemas(false).baselineOnMigrate(false).load();
            int pending = flyway.info().pending().length;
            assertThat(pending).isPositive();
            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(pending);
            assertThat(flyway.migrate().migrationsExecuted).isZero();
            flyway.validate();
            TestPropertyValues.of("spring.datasource.url=" + MYSQL.getJdbcUrl(),
                    "spring.datasource.username=" + MYSQL.getUsername(),
                    "spring.datasource.password=" + MYSQL.getPassword(),
                    "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver").applyTo(context);
        }
    }

    @Autowired BudgetService service;
    @Autowired UserRepository users;
    @Autowired CategoryRepository categories;
    @Autowired MonthlyBudgetRepository budgets;
    @Autowired FixedBudgetItemRepository items;
    @Autowired FixedPaymentRepository payments;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test void v2PreservesLegacyItemsAndPaymentReferences() {
        var legacy = service.get(900001L, YearMonth.of(2020, 1));
        assertThat(legacy.livingBudget().paymentMode()).isEqualTo(com.danielhw99.budget.entity.LivingBudgetPaymentMode.THREE_INSTALLMENTS);
        assertThat(legacy.items()).hasSize(2);
        var pocket = legacy.items().get(0);
        assertThat(pocket.id().value()).isEqualTo(900001L);
        assertThat(pocket.categoryId().value()).isEqualTo(900001L);
        assertThat(pocket.name()).isEqualTo("고정여유비");
        assertThat(pocket.amount()).isEqualTo(50000);
        assertThat(pocket.paid()).isEqualTo(20000);
        assertThat(pocket.remaining()).isEqualTo(30000);
        assertThat(pocket.complete()).isFalse();
        assertThat(legacy.items().get(1).id().value()).isEqualTo(900002L);
        assertThat(legacy.items().get(1).amount()).isEqualTo(100000);
        assertThat(payments.findById(900001L)).isPresent();
    }

    @Test void paymentAggregationIsScopedToTheRequestedBudget() {
        assertThat(payments.sumAmountsByBudgetId(900001L))
                .hasSize(1).first().satisfies(row -> {
                    assertThat(row[0]).isEqualTo(900001L);
                    assertThat(((Number) row[1]).longValue()).isEqualTo(20000L);
                });
        assertThat(payments.sumAmountsByBudgetId(-1L)).isEmpty();
    }

    private YearMonth month() { return YearMonth.now(ZoneId.of("Asia/Seoul")); }

    private User user() {
        String email = UUID.randomUUID() + "@example.com";
        return users.saveAndFlush(new User(email,email,java.util.UUID.randomUUID().toString(), "hash", "v1", LocalDateTime.now()));
    }

    private Category fixedCategory(User user) {
        return categories.saveAndFlush(new Category(user, CategoryScope.FIXED_BUDGET,
                CategoryDirection.NONE, "Rent", "rent"));
    }

    @Test void firstMonthDraftIsNotPersistedAndSetupBecomesReady() {
        User owner = user();
        YearMonth month = month();
        var first = service.prepare(owner.getId(), month);
        assertThat(first.status()).isEqualTo("draft");
        assertThat(first.items()).isEmpty();
        assertThat(items.findByMonthlyBudget_IdOrderByIdAsc(budgets.findByUser_IdAndMonthStart(owner.getId(), month.atDay(1)).orElseThrow().getId()))
                .isEmpty();
        assertCode(ErrorCode.BUDGET_NOT_READY, () -> service.get(owner.getId(), month));
        var ready = service.setup(owner.getId(), month, new SetupInput(List.of(), new LivingBudget(10L, 20L, 30L),month().atDay(1)));
        assertThat(ready.status()).isEqualTo("ready");
        assertThat(ready.items()).isEmpty();
        assertThat(ready.livingBudgetSummary().installments()).hasSize(3);
        assertThat(service.prepare(owner.getId(), month).status()).isEqualTo("ready");
        assertCode(ErrorCode.CONFLICT, () -> service.setup(owner.getId(), month, new SetupInput(List.of(), new LivingBudget(1L, 1L, 1L),month().atDay(1))));
    }

    @Test void previousMonthCopiesOnceWithNewItemIdAndSetupKeepsId() {
        User owner = user();
        Category category = fixedCategory(owner);
        YearMonth month = month();
        MonthlyBudget previous = budgets.saveAndFlush(new MonthlyBudget(owner, month.minusMonths(1).atDay(1),
                BudgetSetupStatus.READY, 10L, 20L, 30L));
        FixedBudgetItem original = items.saveAndFlush(new FixedBudgetItem(previous, category,
                "Rent", 100L));
        var copy = service.prepare(owner.getId(), month);
        assertThat(copy.copiedFromMonth()).isEqualTo(month.minusMonths(1).toString());
        assertThat(copy.items()).singleElement().satisfies(item -> {
            assertThat(item.id().value()).isNotEqualTo(original.getId());
            assertThat(item.amount()).isEqualTo(100L);
        });
        assertThat(service.prepare(owner.getId(), month).copiedFromMonth()).isNull();
        assertThat(service.prepare(owner.getId(), month).items()).hasSize(1);
        var copied = copy.items().get(0);
        var ready = service.setup(owner.getId(), month, new SetupInput(List.of(new SetupItem(copied.id(),
                "Rent changed", new ApiId(category.getId()), 120L)), new LivingBudget(10L, 20L, 30L),month().atDay(1)));
        assertThat(ready.items()).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo(copied.id());
            assertThat(item.name()).isEqualTo("Rent changed");
        });
        assertCode(ErrorCode.BUDGET_READ_ONLY, () -> service.prepare(owner.getId(), month.minusMonths(1)));
        assertCode(ErrorCode.FUTURE_MONTH_NOT_ALLOWED, () -> service.prepare(owner.getId(), month.plusMonths(1)));
    }

    @Test void emptyPreviousMonthDoesNotBecomeFirstMonthPlaceholderOnRetry() {
        User owner = user();
        YearMonth month = month();
        budgets.saveAndFlush(new MonthlyBudget(owner, month.minusMonths(1).atDay(1),
                BudgetSetupStatus.DRAFT, null, null, null));
        assertThat(service.prepare(owner.getId(), month).items()).isEmpty();
        assertThat(service.prepare(owner.getId(), month).items()).isEmpty();
    }

    @Test void readyCrudGuardsPaymentsAndOwnership() {
        User owner = user();
        User outsider = user();
        Category category = fixedCategory(owner);
        YearMonth month = month();
        service.prepare(owner.getId(), month);
        service.setup(owner.getId(), month, new SetupInput(List.of(), new LivingBudget(10L, 20L, 30L),month().atDay(1)));
        var input = new ItemInput("Rent", new ApiId(category.getId()), 100L);
        var created = service.createItem(owner.getId(), month, input);
        assertCode(ErrorCode.NOT_FOUND, () -> service.updateItem(outsider.getId(), month, created.id().value(), input));
        assertCode(ErrorCode.NOT_FOUND, () -> service.deleteItem(outsider.getId(), month, created.id().value()));
        FixedBudgetItem item = items.findById(created.id().value()).orElseThrow();
        payments.saveAndFlush(new FixedPayment(item, month.atDay(1), LocalTime.NOON, "paid", 60L));
        assertCode(ErrorCode.BUDGET_BELOW_PAID, () -> service.updateItem(owner.getId(), month, created.id().value(),
                new ItemInput("Rent", new ApiId(category.getId()), 50L)));
        assertCode(ErrorCode.REFERENCED, () -> service.deleteItem(owner.getId(), month, created.id().value()));
        assertThat(service.get(owner.getId(), month).items().get(0).paid()).isEqualTo(60);
        assertThat(service.updateItem(owner.getId(), month, created.id().value(),
                new ItemInput("Rent", new ApiId(category.getId()), 80L)).amount()).isEqualTo(80);
        assertThat(service.updateLivingBudget(owner.getId(), month, new LivingBudget(1L, 1L, 1L)).livingBudget().weekday()).isEqualTo(1);
        var removable = service.createItem(owner.getId(), month, input);
        service.deleteItem(owner.getId(), month, removable.id().value());
        assertCode(ErrorCode.NOT_FOUND, () -> service.deleteItem(owner.getId(), month, removable.id().value()));
    }

    @Test void setupValidationRollsBackAndFormerAllowanceIsOrdinary() {
        User owner = user();
        Category category = fixedCategory(owner);
        YearMonth month = month();
        service.prepare(owner.getId(), month);
        var allowance = new SetupItem(null, "Pocket", new ApiId(category.getId()), 1L);
        assertCode(ErrorCode.VALIDATION, () -> service.setup(owner.getId(), month,
                new SetupInput(List.of(allowance), new LivingBudget(0L, 1L, 1L),month().atDay(1))));
        assertThat(budgets.findByUser_IdAndMonthStart(owner.getId(), month.atDay(1)).orElseThrow().getSetupStatus())
                .isEqualTo(BudgetSetupStatus.DRAFT);
        assertThat(items.findByMonthlyBudget_IdOrderByIdAsc(budgets.findByUser_IdAndMonthStart(owner.getId(), month.atDay(1)).orElseThrow().getId()))
                .isEmpty();
        service.setup(owner.getId(), month, new SetupInput(List.of(allowance), new LivingBudget(1L, 1L, 1L),month().atDay(1)));
        var summary = service.get(owner.getId(), month);
        assertThat(summary.items().get(0).paid()).isZero();
        assertThat(summary.items().get(0).remaining()).isEqualTo(1);
        assertThat(summary.items().get(0).complete()).isFalse();
        service.createItem(owner.getId(), month, new ItemInput("Other", new ApiId(category.getId()), 2L));
        assertThat(service.get(owner.getId(), month).items()).hasSize(2);
    }

    @Test void uncategorizedBudgetCanBeCreatedEditedAndCompleted() {
        var owner = user();
        var month = month();
        service.prepare(owner.getId(), month);
        var ready = service.setup(owner.getId(), month, new SetupInput(
                List.of(new SetupItem(null, "미분류", null, 100L)), new LivingBudget(10L, 20L, 30L),month().atDay(1)));
        var item = ready.items().getFirst();
        assertThat(item.categoryId()).isNull();
        assertThat(service.get(owner.getId(), month).fixedTotal()).isEqualTo(100L);
        assertThat(service.updateItem(owner.getId(), month, item.id().value(),
                new ItemInput("수정", null, 200L)).categoryId()).isNull();
        assertThat(service.createItem(owner.getId(), month, new ItemInput("추가", null, 50L)).categoryId()).isNull();
        assertThat(service.get(owner.getId(), month).fixedTotal()).isEqualTo(250L);
    }

    private void assertCode(ErrorCode code, Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOf(ApiException.class)
                .extracting("errorCode").isEqualTo(code);
    }

    @Test void livingBudgetIsRequiredAndFailedUpdatesPreserveTheReadyBudget() {
        var owner=user();var current=month();var id=owner.getId();
        assertThat(service.prepare(id,current).livingBudget().weekday()).isNull();
        var missing=new LivingBudget(com.danielhw99.budget.entity.LivingBudgetPaymentMode.THREE_INSTALLMENTS,null,null,null);
        assertCode(ErrorCode.VALIDATION,()->service.setup(id,current,new SetupInput(List.of(),missing,month().atDay(1))));
        assertCode(ErrorCode.BUDGET_NOT_READY,()->service.get(id,current));
        var saved=service.setup(id,current,new SetupInput(List.of(),new LivingBudget(11000L,15000L,10000L),month().atDay(1)));
        assertThat(saved.items()).isEmpty();assertThat(saved.livingBudgetSummary().total()).isPositive();
        assertCode(ErrorCode.VALIDATION,()->service.updateLivingBudget(id,current,missing));
        assertThat(service.get(id,current).livingBudget().weekday()).isEqualTo(11000);
        var changed=service.updateLivingBudget(id,current,new LivingBudget(com.danielhw99.budget.entity.LivingBudgetPaymentMode.MONTH_START,11000L,15000L,10000L));
        assertThat(changed.livingBudgetSummary().installments()).containsExactly(changed.livingBudgetSummary().total(),0L,0L);
        assertCode(ErrorCode.BUDGET_READ_ONLY,()->service.updateLivingBudget(id,current.minusMonths(1),new LivingBudget(1L,1L,1L)));
    }
    @Test void copiesPreviousAmountsAndPaymentModeAsUnconfirmedDraft() {
        var owner=user();var current=month();
        var previous=new MonthlyBudget(owner,current.minusMonths(1).atDay(1),BudgetSetupStatus.READY,11000L,15000L,10000L);
        previous.configureLivingBudget(com.danielhw99.budget.entity.LivingBudgetPaymentMode.MONTH_START,11000L,15000L,10000L);
        budgets.saveAndFlush(previous);
        var draft=service.prepare(owner.getId(),current);
        assertThat(draft.status()).isEqualTo("draft");
        assertThat(draft.livingBudget().weekday()).isEqualTo(11000);
        assertThat(draft.livingBudget().paymentMode()).isEqualTo(com.danielhw99.budget.entity.LivingBudgetPaymentMode.MONTH_START);
        assertCode(ErrorCode.BUDGET_NOT_READY,()->service.get(owner.getId(),current));
    }
    @Test void v10RejectsInvalidReadyValuesAndRemovedLivingBudgetFlag() {
        var owner=user();var current=month();service.prepare(owner.getId(),current);
        service.setup(owner.getId(),current,new SetupInput(List.of(),new LivingBudget(1L,1L,1L),month().atDay(1)));
        for(String assignment:List.of("living_budget_weekday=NULL","living_budget_weekday=0","living_budget_saturday=-1","living_budget_sunday=10000000000","living_budget_payment_mode='INVALID'")) {
            assertThatThrownBy(()->jdbc.update("UPDATE monthly_budgets SET "+assignment+" WHERE user_id=?",owner.getId())).isInstanceOf(org.springframework.dao.DataAccessException.class);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='monthly_budgets' AND column_name='living_budget_enabled'",Long.class)).isZero();
        assertThat(service.get(owner.getId(),current).livingBudget().weekday()).isEqualTo(1);
    }

    @Test void firstStartDateIsProposedSavedAndCannotBeChanged() {
        var owner=user();var month=month();var today=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        var draft=service.prepare(owner.getId(),month);assertThat(draft.livingBudgetStartDateEditable()).isTrue();assertThat(draft.livingBudgetStartDate()).isEqualTo(today);
        for(var date:List.of(today.plusDays(1),month.minusMonths(1).atEndOfMonth()))
            assertCode(ErrorCode.VALIDATION,()->service.setup(owner.getId(),month,new SetupInput(List.of(),new LivingBudget(11000L,11000L,11000L),date)));
        var saved=service.setup(owner.getId(),month,new SetupInput(List.of(),new LivingBudget(11000L,11000L,11000L),today));
        assertThat(saved.livingBudgetStartDate()).isEqualTo(today);assertThat(saved.livingBudgetSummary().total()).isEqualTo((month.lengthOfMonth()-today.getDayOfMonth()+1)*11000L);
        assertCode(ErrorCode.CONFLICT,()->service.setup(owner.getId(),month,new SetupInput(List.of(),new LivingBudget(1L,1L,1L),month.atDay(1))));
        assertThat(service.updateLivingBudget(owner.getId(),month,new LivingBudget(20000L,20000L,20000L)).livingBudgetStartDate()).isEqualTo(today);
        assertThat(service.prepare(owner.getId(),month).livingBudgetStartDateEditable()).isFalse();
    }
    @Test void laterMonthStartsOnFirstAndDoesNotCopyPriorStart() {
        var owner=user();var month=month();var previous=new MonthlyBudget(owner,month.minusMonths(1).atDay(1),BudgetSetupStatus.DRAFT,11000L,11000L,11000L);
        previous.selectLivingBudgetStartDate(month.minusMonths(1).atDay(17));previous.finishSetup();budgets.saveAndFlush(previous);
        var draft=service.prepare(owner.getId(),month);assertThat(draft.livingBudgetStartDate()).isEqualTo(month.atDay(1));assertThat(draft.livingBudgetStartDateEditable()).isFalse();
        if(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul")).getDayOfMonth()>1)
            assertCode(ErrorCode.VALIDATION,()->service.setup(owner.getId(),month,new SetupInput(List.of(),new LivingBudget(1L,1L,1L),month.atDay(2))));
    }
}
