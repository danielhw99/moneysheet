package com.danielhw99.budget.entity;

import java.time.LocalDate;

import com.danielhw99.common.persistence.BaseEntity;
import com.danielhw99.user.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "monthly_budgets")
public class MonthlyBudget extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "month_start", nullable = false)
    private LocalDate monthStart;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "setup_status", nullable = false, length = 10)
    private BudgetSetupStatus setupStatus;

    @Column(name = "living_budget_weekday", nullable = true)
    private Long livingBudgetWeekday;

    @Column(name = "living_budget_saturday", nullable = true)
    private Long livingBudgetSaturday;

    @Column(name = "living_budget_sunday", nullable = true)
    private Long livingBudgetSunday;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name="living_budget_payment_mode",nullable=false,length=20)
    private LivingBudgetPaymentMode livingBudgetPaymentMode=LivingBudgetPaymentMode.THREE_INSTALLMENTS;

    public LivingBudgetPaymentMode getLivingBudgetPaymentMode() { return livingBudgetPaymentMode; }
    public void copyLivingBudgetSettings(MonthlyBudget source) {
        livingBudgetPaymentMode=source.livingBudgetPaymentMode;
    }
    public void configureLivingBudget(LivingBudgetPaymentMode mode, Long weekday, Long saturday, Long sunday) {
        livingBudgetPaymentMode=mode;
        livingBudgetWeekday=weekday;livingBudgetSaturday=saturday;livingBudgetSunday=sunday;
    }
    public void finishSetup() { if(livingBudgetStartDate==null)livingBudgetStartDate=monthStart; setupStatus=BudgetSetupStatus.READY; }

    @Column(name="living_budget_start_date")
    private LocalDate livingBudgetStartDate;
    public LocalDate getLivingBudgetStartDate() { return livingBudgetStartDate; }
    public void selectLivingBudgetStartDate(LocalDate date) {
        if(setupStatus!=BudgetSetupStatus.DRAFT) throw new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.CONFLICT);
        livingBudgetStartDate=date;
    }

    protected MonthlyBudget() {
    }

    public MonthlyBudget(
            User user,
            LocalDate monthStart,
            BudgetSetupStatus setupStatus,
            Long livingBudgetWeekday,
            Long livingBudgetSaturday,
            Long livingBudgetSunday) {
        this.user = user;
        this.monthStart = monthStart;
        this.setupStatus = setupStatus;
        this.livingBudgetStartDate = setupStatus==BudgetSetupStatus.READY?monthStart:null;
        this.livingBudgetWeekday = livingBudgetWeekday;
        this.livingBudgetSaturday = livingBudgetSaturday;
        this.livingBudgetSunday = livingBudgetSunday;
    }

    public User getUser() {
        return user;
    }

    public LocalDate getMonthStart() {
        return monthStart;
    }

    public BudgetSetupStatus getSetupStatus() {
        return setupStatus;
    }

    public Long getLivingBudgetWeekday() {
        return livingBudgetWeekday;
    }

    public Long getLivingBudgetSaturday() {
        return livingBudgetSaturday;
    }

    public Long getLivingBudgetSunday() {
        return livingBudgetSunday;
    }

    public void finishSetup(long weekday, long saturday, long sunday) {
        updateLivingBudget(weekday, saturday, sunday);
        if(livingBudgetStartDate==null)livingBudgetStartDate=monthStart;
        setupStatus = BudgetSetupStatus.READY;
    }

    public void updateLivingBudget(long weekday, long saturday, long sunday) {
        livingBudgetWeekday = weekday;
        livingBudgetSaturday = saturday;
        livingBudgetSunday = sunday;
    }
}
