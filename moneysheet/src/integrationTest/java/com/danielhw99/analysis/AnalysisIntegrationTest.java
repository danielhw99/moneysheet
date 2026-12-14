package com.danielhw99.analysis;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import com.danielhw99.budget.entity.MonthlyBudget;
import com.danielhw99.budget.entity.BudgetSetupStatus;
import com.danielhw99.budget.repository.MonthlyBudgetRepository;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.mysql.MySQLContainer;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties={"spring.jpa.hibernate.ddl-auto=validate","spring.flyway.enabled=false","spring.profiles.active=local"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers=AnalysisIntegrationTest.Database.class)
@org.springframework.transaction.annotation.Transactional
class AnalysisIntegrationTest {
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("moneysheet_analysis66_test")
            .withCreateContainerCmdModifier(command -> command.getHostConfig().withPortBindings(
                    new com.github.dockerjava.api.model.PortBinding(
                            com.github.dockerjava.api.model.Ports.Binding.bindIp("127.0.0.1"),
                            com.github.dockerjava.api.model.ExposedPort.tcp(3306))));

    static class Database implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override public void initialize(ConfigurableApplicationContext context) {
            MYSQL.start();
            Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                    .cleanDisabled(true).createSchemas(false).baselineOnMigrate(false).load().migrate();
            TestPropertyValues.of("spring.datasource.url=" + MYSQL.getJdbcUrl(),
                    "spring.datasource.username=" + MYSQL.getUsername(),
                    "spring.datasource.password=" + MYSQL.getPassword(),
                    "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver").applyTo(context);
        }
    }

    @Autowired com.danielhw99.analysis.service.AnalysisService analysis;
    @Autowired UserRepository users;
    @Autowired MonthlyBudgetRepository budgets;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    final YearMonth month=YearMonth.of(2026,12);
    User user() {
        String key=UUID.randomUUID().toString();
        User user=new User(key+"@example.com",key+"@example.com",key,"hash","v1",LocalDateTime.now());
        user.initializePaymentMethods();return users.saveAndFlush(user);
    }
    MonthlyBudget budget(User user,YearMonth selected,BudgetSetupStatus status) {
        return budgets.saveAndFlush(new MonthlyBudget(user,selected.atDay(1),status,10L,10L,10L));
    }
    long insert(String table,String columns,Object... values) {
        var keys=new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update(connection->{
            var statement=connection.prepareStatement("INSERT INTO "+table+" ("+columns+",created_at,updated_at) VALUES ("+
                    String.join(",",java.util.Collections.nCopies(values.length,"?"))+",NOW(6),NOW(6))",java.sql.Statement.RETURN_GENERATED_KEYS);
            for(int i=0;i<values.length;i++)statement.setObject(i+1,values[i]);return statement;
        },keys);
        return keys.getKey().longValue();
    }
    long method(User user,String direction,String name) {
        return jdbc.queryForObject("SELECT id FROM payment_methods WHERE user_id=? AND direction=? AND name_key=?",Long.class,user.getId(),direction,name);
    }
    long category(User user,String scope,String direction,String name) {
        return insert("categories","user_id,scope,direction,name,name_key",user.getId(),scope,direction,name,name);
    }
    void transaction(MonthlyBudget budget,int day,String direction,long amount,Long category,Long method) {
        insert("main_transactions","monthly_budget_id,occurred_on,occurred_time,title,amount,direction,category_id,payment_method_id",
                budget.getId(),budget.getMonthStart().withDayOfMonth(day),LocalTime.NOON,"record",amount,direction,category,method);
    }
    long item(MonthlyBudget budget,Long category,String name,long amount) {
        return insert("fixed_budget_items","monthly_budget_id,category_id,name,amount",budget.getId(),category,name,amount);
    }
    void pay(long item,int day,long amount,Long method) {
        insert("fixed_payments","fixed_budget_item_id,occurred_on,occurred_time,title,amount,payment_method_id",item,month.atDay(day),LocalTime.NOON,"payment",amount,method);
    }
    @Test void mysqlGroupsWholeMonthAndSeparatesUsersSourcesAndDirections() {
        var owner=user();var other=user();var selected=budget(owner,month,BudgetSetupStatus.READY);
        var prior=budget(owner,month.minusMonths(1),BudgetSetupStatus.READY);var foreign=budget(other,month,BudgetSetupStatus.READY);
        long cash=method(owner,"EXPENSE","현금"),card=method(owner,"EXPENSE","신용카드"),incomeMethod=method(owner,"INCOME","현금");
        long livingBudget=category(owner,"MAIN_TRANSACTION","EXPENSE","LivingBudget"),bills=category(owner,"FIXED_BUDGET","NONE","Bills");
        transaction(selected,1,"EXPENSE",100,livingBudget,cash);transaction(selected,31,"EXPENSE",200,livingBudget,card);
        transaction(selected,10,"EXPENSE",50,null,null);transaction(selected,20,"EXPENSE",150,livingBudget,cash);
        transaction(selected,2,"INCOME",80,null,incomeMethod);
        transaction(prior,1,"EXPENSE",700,null,cash);transaction(foreign,1,"EXPENSE",900,null,method(other,"EXPENSE","현금"));
        long rent=item(selected,bills,"Rent",1000);item(selected,bills,"Unpaid",500);
        pay(rent,1,300,cash);pay(rent,31,200,card);
        insert("monthly_cash_flows","monthly_budget_id,occurred_on,occurred_time,title,amount,kind,payment_method_id",selected.getId(),month.atDay(1),LocalTime.NOON,"income",10000,"INCOME",incomeMethod);
        insert("monthly_cash_flows","monthly_budget_id,occurred_on,occurred_time,title,amount,kind,payment_method_id",selected.getId(),month.atDay(2),LocalTime.NOON,"extra",400,"EXTRA_EXPENSE",cash);
        insert("money_memos","monthly_budget_id,occurred_on,occurred_time,title,amount,direction,payment_method_id",selected.getId(),month.atDay(3),LocalTime.NOON,"memo",999,"EXPENSE",cash);
        var overview=analysis.overview(owner.getId(),month);
        assertThat(overview.paymentUsage().transactionExpense()).isEqualTo(500);assertThat(overview.paymentUsage().fixedPaid()).isEqualTo(500);
        assertThat(overview.paymentUsage().total()).isEqualTo(1000);
        assertThat(overview.paymentUsage().rows()).extracting(row->row.amount()).containsExactly(550L,400L,50L);
        assertThat(overview.budgetSummary().income()).isEqualTo(10000);assertThat(overview.budgetSummary().extra()).isEqualTo(400);
        assertThat(overview.budgetSummary().net()).isEqualTo(7790);
        var categories=analysis.transactions(owner.getId(),month,com.danielhw99.transaction.api.TransactionDirectionValue.EXPENSE,com.danielhw99.analysis.api.TransactionAnalysisGroup.CATEGORY);
        assertThat(categories.total()).isEqualTo(500);assertThat(categories.rows()).extracting(row->row.amount()).containsExactly(450L,50L);
        var income=analysis.transactions(owner.getId(),month,com.danielhw99.transaction.api.TransactionDirectionValue.INCOME,com.danielhw99.analysis.api.TransactionAnalysisGroup.PAYMENT_METHOD);
        assertThat(income.total()).isEqualTo(80);assertThat(income.rows().getFirst().id().value()).isEqualTo(incomeMethod);
        var fixed=analysis.fixedPayments(owner.getId(),month,com.danielhw99.analysis.api.FixedAnalysisGroup.BUDGET_ITEM);
        assertThat(fixed.budgetTotal()).isEqualTo(1500);assertThat(fixed.paidTotal()).isEqualTo(500);assertThat(fixed.remainingTotal()).isEqualTo(1000);
        assertThat(fixed.rows()).extracting(row->row.amount()).containsExactly(500L,0L);
        var methods=analysis.fixedPayments(owner.getId(),month,com.danielhw99.analysis.api.FixedAnalysisGroup.PAYMENT_METHOD);
        assertThat(methods.rows()).extracting(row->row.amount()).containsExactly(300L,200L);
        assertThat(methods.rows()).allSatisfy(row->{assertThat(row.budget()).isNull();assertThat(row.remaining()).isNull();});
    }
    @Test void persistedMonthsArePrivateAndDraftOrMissingReadsNeverCreateBudget() {
        var owner=user();var other=user();budget(owner,month,BudgetSetupStatus.READY);budget(owner,month.minusMonths(1),BudgetSetupStatus.DRAFT);
        budget(other,month.minusMonths(2),BudgetSetupStatus.READY);
        long before=budgets.count();
        assertThat(analysis.months(owner.getId()).items()).extracting(row->row.month()).containsExactly(month,month.minusMonths(1));
        assertThat(analysis.months(owner.getId()).items()).extracting(row->row.status()).containsExactly("ready","draft");
        assertThat(analysis.months(user().getId()).items()).isEmpty();
        for(YearMonth blocked:List.of(month.minusMonths(1),month.minusMonths(2),month.plusMonths(1))) {
            assertThatThrownBy(()->analysis.overview(owner.getId(),blocked)).isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.BUDGET_NOT_READY);
            assertThatThrownBy(()->analysis.transactions(owner.getId(),blocked,com.danielhw99.transaction.api.TransactionDirectionValue.EXPENSE,com.danielhw99.analysis.api.TransactionAnalysisGroup.CATEGORY)).isInstanceOf(ApiException.class);
            assertThatThrownBy(()->analysis.fixedPayments(owner.getId(),blocked,com.danielhw99.analysis.api.FixedAnalysisGroup.BUDGET_ITEM)).isInstanceOf(ApiException.class);
        }
        assertThat(budgets.count()).isEqualTo(before);
    }
    @Test void currentNamesAndDeletedGroupsRemainVisibleWithoutLosingAmounts() {
        var owner=user();var selected=budget(owner,month,BudgetSetupStatus.READY);
        long category=category(owner,"MAIN_TRANSACTION","EXPENSE","Old"),method=method(owner,"EXPENSE","현금");
        transaction(selected,1,"EXPENSE",123,category,method);
        jdbc.update("UPDATE categories SET name='Renamed',name_key='Renamed' WHERE id=?",category);
        var grouping=com.danielhw99.analysis.api.TransactionAnalysisGroup.CATEGORY;
        assertThat(analysis.transactions(owner.getId(),month,com.danielhw99.transaction.api.TransactionDirectionValue.EXPENSE,grouping).rows().getFirst().name()).isEqualTo("Renamed");
        jdbc.update("DELETE FROM categories WHERE id=?",category);jdbc.update("DELETE FROM payment_methods WHERE id=?",method);
        var deleted=analysis.transactions(owner.getId(),month,com.danielhw99.transaction.api.TransactionDirectionValue.EXPENSE,grouping);
        assertThat(deleted.total()).isEqualTo(123);assertThat(deleted.rows().getFirst().name()).isEqualTo("미분류");assertThat(deleted.rows().getFirst().id()).isNull();
        var methods=analysis.overview(owner.getId(),month).paymentUsage();
        assertThat(methods.total()).isEqualTo(123);assertThat(methods.rows().getFirst().name()).isEqualTo("미지정");
    }
    @Test void swaggerHasDedicatedAnalysisGroupAndAllFourOperations() throws Exception {
        mvc.perform(get("/v3/api-docs/analysis")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v2/analysis/months'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v2/months/{month}/analysis'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v2/months/{month}/analysis/transactions'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v2/months/{month}/analysis/fixed-payments'].get").exists());
    }
}
