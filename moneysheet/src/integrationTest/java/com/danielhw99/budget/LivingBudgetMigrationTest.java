package com.danielhw99.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.mysql.MySQLContainer;

class LivingBudgetMigrationTest {
    private Flyway migrations(MySQLContainer db,String target) {
        return Flyway.configure().dataSource(db.getJdbcUrl(),db.getUsername(),db.getPassword())
                .target(target).cleanDisabled(true).createSchemas(false).baselineOnMigrate(false).load();
    }
    private List<List<Object>> rows(Connection c,String sql) throws Exception {
        var result=new ArrayList<List<Object>>();
        try(var statement=c.createStatement();var rs=statement.executeQuery(sql)) {
            while(rs.next()) {
                var row=new ArrayList<Object>();
                for(int i=1;i<=rs.getMetaData().getColumnCount();i++)row.add(rs.getObject(i));
                result.add(row);
            }
        }
        return result;
    }
    @Test void v22RenamesOnlyAndPreservesRelationsNullsChecksAndValues() throws Exception {
        try(var db=new MySQLContainer("mysql:8.4.13").withDatabaseName("living_budget_migration")
                .withCreateContainerCmdModifier(command->command.getHostConfig().withPortBindings(
                        new com.github.dockerjava.api.model.PortBinding(
                                com.github.dockerjava.api.model.Ports.Binding.bindIp("127.0.0.1"),
                                com.github.dockerjava.api.model.ExposedPort.tcp(3306))))) {
            db.start();migrations(db,"21").migrate();
            try(var c=DriverManager.getConnection(db.getJdbcUrl(),db.getUsername(),db.getPassword());var statement=c.createStatement()) {
                statement.executeUpdate("INSERT INTO users(id,email,email_key,nickname,password_hash,privacy_policy_version,privacy_agreed_at,created_at,updated_at) VALUES (1,'fixture@example.com','fixture@example.com','Fixture','hash','v1',NOW(6),NOW(6),NOW(6))");
                statement.executeUpdate("INSERT INTO monthly_budgets(id,user_id,month_start,setup_status,food_payment_mode,food_start_date,food_weekday,food_saturday,food_sunday,created_at,updated_at) VALUES (1,1,'2026-10-01','DRAFT','THREE_INSTALLMENTS',NULL,NULL,NULL,NULL,NOW(6),NOW(6)),(2,1,'2026-11-01','READY','MONTH_START','2026-11-01',11000,15000,10000,NOW(6),NOW(6)),(3,1,'2026-12-01','READY','THREE_INSTALLMENTS','2026-12-14',9999999999,1,12345,NOW(6),NOW(6))");
                statement.executeUpdate("INSERT INTO fixed_budget_items(id,monthly_budget_id,name,amount,created_at,updated_at) VALUES(1,3,'Rent',500000,NOW(6),NOW(6))");
                statement.executeUpdate("INSERT INTO main_transactions(id,monthly_budget_id,occurred_on,occurred_time,title,amount,direction,created_at,updated_at) VALUES(1,3,'2026-12-14','12:30','Expense',11000,'EXPENSE',NOW(6),NOW(6))");
                statement.executeUpdate("INSERT INTO money_memos(id,monthly_budget_id,occurred_on,occurred_time,title,amount,direction,created_at,updated_at) VALUES(1,3,'2026-12-14','12:30','Settlement',15000,'EXPENSE',NOW(6),NOW(6))");
                statement.executeUpdate("INSERT INTO fixed_payments(id,fixed_budget_item_id,occurred_on,occurred_time,title,amount,created_at,updated_at) VALUES(1,1,'2026-12-14','12:30','Partial',100000,NOW(6),NOW(6))");
                String projection="SELECT id,user_id,month_start,setup_status,food_payment_mode,food_start_date,food_weekday,food_saturday,food_sunday,created_at,updated_at FROM monthly_budgets ORDER BY id";
                var before=rows(c,projection);
                String linked="SELECT b.id,f.id,t.id,m.id,p.id,f.amount,t.amount,m.amount,p.amount FROM monthly_budgets b JOIN fixed_budget_items f ON f.monthly_budget_id=b.id JOIN main_transactions t ON t.monthly_budget_id=b.id JOIN money_memos m ON m.monthly_budget_id=b.id JOIN fixed_payments p ON p.fixed_budget_item_id=f.id";
                var relations=rows(c,linked);
                var latest=migrations(db,"22");assertThat(latest.migrate().migrationsExecuted).isEqualTo(1);
                latest.validate();assertThat(latest.migrate().migrationsExecuted).isZero();
                assertThat(rows(c,projection.replace("food_","living_budget_"))).isEqualTo(before);
                assertThat(rows(c,linked)).isEqualTo(relations);
                assertThat(rows(c,"SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='monthly_budgets' AND column_name LIKE 'food_%'")).isEmpty();
                for(String invalid:List.of("living_budget_weekday=0","living_budget_weekday=NULL","living_budget_sunday=10000000000","living_budget_payment_mode='INVALID'","living_budget_start_date=NULL","living_budget_start_date='2027-01-01'")) {
                    assertThatThrownBy(()->statement.executeUpdate("UPDATE monthly_budgets SET "+invalid+" WHERE id=3")).isInstanceOf(java.sql.SQLException.class);
                }
                assertThat(rows(c,projection.replace("food_","living_budget_"))).isEqualTo(before);
            }
        }
    }
}
