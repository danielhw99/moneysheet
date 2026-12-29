package com.danielhw99.user;

import org.springframework.jdbc.core.JdbcTemplate;

public final class AccountFixture {
 private AccountFixture() { }
 public static long seed(JdbcTemplate jdbc,long id){
  jdbc.update("INSERT INTO categories(user_id,scope,direction,name,name_key,created_at,updated_at) VALUES (?,'FIXED_BUDGET','NONE','Rent','rent',NOW(6),NOW(6))",id);
  long cat=jdbc.queryForObject("SELECT id FROM categories WHERE user_id=?",Long.class,id);
  jdbc.update("INSERT INTO monthly_budgets(user_id,month_start,living_budget_start_date,setup_status,living_budget_weekday,living_budget_saturday,living_budget_sunday,created_at,updated_at) VALUES (?,'2026-11-01','2026-11-01','READY',11000,15000,10000,NOW(6),NOW(6))",id);
  long budget=jdbc.queryForObject("SELECT id FROM monthly_budgets WHERE user_id=?",Long.class,id);
  jdbc.update("INSERT INTO fixed_budget_items(monthly_budget_id,category_id,name,amount,created_at,updated_at) VALUES (?,?,'Rent',10000,NOW(6),NOW(6))",budget,cat);
  long item=jdbc.queryForObject("SELECT id FROM fixed_budget_items WHERE monthly_budget_id=?",Long.class,budget);
  jdbc.update("INSERT INTO fixed_payments(fixed_budget_item_id,occurred_on,occurred_time,title,amount,created_at,updated_at) VALUES (?,'2026-11-01','12:00','Rent',100,NOW(6),NOW(6))",item);
  jdbc.update("INSERT INTO main_transactions(monthly_budget_id,occurred_on,occurred_time,title,amount,direction,created_at,updated_at) VALUES (?,'2026-11-01','12:00','LivingBudget',100,'EXPENSE',NOW(6),NOW(6))",budget);
  jdbc.update("INSERT INTO money_memos(monthly_budget_id,occurred_on,occurred_time,title,amount,direction,created_at,updated_at) VALUES (?,'2026-11-01','12:00','Memo',100,'EXPENSE',NOW(6),NOW(6))",budget);
  jdbc.update("INSERT INTO monthly_cash_flows(monthly_budget_id,occurred_on,occurred_time,title,amount,kind,created_at,updated_at) VALUES (?,'2026-11-01','12:00','Income',100,'INCOME',NOW(6),NOW(6))",budget);
  return budget;
 }
}
