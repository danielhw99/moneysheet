package com.danielhw99.cashflow.service;

import com.danielhw99.user.repository.UserRepository;

import com.danielhw99.auth.security.ActiveAccount;

import java.time.YearMonth;
import com.danielhw99.cashflow.api.CashFlowInput;
import com.danielhw99.cashflow.api.CashFlowResponse;
import com.danielhw99.cashflow.api.CashFlowKindValue;
import com.danielhw99.cashflow.entity.MonthlyCashFlow;
import com.danielhw99.cashflow.repository.MonthlyCashFlowRepository;
import com.danielhw99.budget.entity.MonthlyBudget;
import com.danielhw99.budget.entity.BudgetSetupStatus;
import com.danielhw99.budget.repository.MonthlyBudgetRepository;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CashFlowService {
    private final MonthlyCashFlowRepository records;
    private final MonthlyBudgetRepository budgets;
    private final UserRepository users;
    private final com.danielhw99.paymentmethod.service.PaymentMethodSelection paymentMethods;
    public CashFlowService(MonthlyCashFlowRepository records, MonthlyBudgetRepository budgets, UserRepository users, com.danielhw99.paymentmethod.service.PaymentMethodSelection paymentMethods) {
        this.paymentMethods = paymentMethods;
        this.users=users;
        this.records = records; this.budgets = budgets;
    }
    @Transactional
    public CashFlowResponse create(Long owner, YearMonth month, CashFlowInput input) {
        lockOwner(owner);
        MonthlyBudget budget = readyBudget(owner, month);
        validate(month, input);
        var method = selectMethod(owner, input);
        var record = new MonthlyCashFlow(budget, input.date(), input.time(), input.title().strip(), input.amount(), input.kind().entityValue());
        record.setPaymentMethod(method);
        return response(records.saveAndFlush(record));
    }
    @Transactional(readOnly = true)
    public CashFlowResponse get(Long owner, YearMonth month, Long id) { return response(owned(owner, month, id)); }
    @Transactional
    public CashFlowResponse update(Long owner, YearMonth month, Long id, CashFlowInput input) {
        lockOwner(owner);
        MonthlyCashFlow record = owned(owner, month, id);
        validate(month, input);
        if (record.getKind() != input.kind().entityValue()) throw new ApiException(ErrorCode.VALIDATION);
        var method = selectMethod(owner, input);
        record.update(input.date(), input.time(), input.title().strip(), input.amount());
        record.setPaymentMethod(method);
        return response(record);
    }
    @Transactional
    public void delete(Long owner, YearMonth month, Long id) {
        lockOwner(owner); records.delete(owned(owner, month, id)); }
    private void lockOwner(Long owner) {
        ActiveAccount.requireCurrent(users.findWithLockingById(owner)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED)));
    }
    private MonthlyBudget readyBudget(Long owner, YearMonth month) {
        MonthlyBudget budget = budgets.findByUser_IdAndMonthStart(owner, month.atDay(1))
                .orElseThrow(() -> new ApiException(ErrorCode.BUDGET_NOT_READY));
        requireReady(budget);
        return budget;
    }
    private MonthlyCashFlow owned(Long owner, YearMonth month, Long id) {
        if (id == null || id < 1) throw new ApiException(ErrorCode.VALIDATION);
        MonthlyCashFlow record = records.findById(id)
                .filter(row -> row.getMonthlyBudget().getUser().getId().equals(owner)
                        && row.getMonthlyBudget().getMonthStart().equals(month.atDay(1)))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        requireReady(record.getMonthlyBudget());
        return record;
    }
    private void requireReady(MonthlyBudget budget) {
        if (budget.getSetupStatus() != BudgetSetupStatus.READY) throw new ApiException(ErrorCode.BUDGET_NOT_READY);
    }
    private void validate(YearMonth month, CashFlowInput input) {
        if (input == null || input.date() == null || !YearMonth.from(input.date()).equals(month)
                || input.time() == null || input.time().getSecond() != 0 || input.time().getNano() != 0
                || input.title() == null || input.title().strip().isEmpty()
                || input.title().strip().codePointCount(0, input.title().strip().length()) > 255
                || input.amount() == null || input.amount() < 1 || input.amount() > 9_999_999_999L
                || input.kind() == null) throw new ApiException(ErrorCode.VALIDATION);
    }
    private com.danielhw99.paymentmethod.entity.PaymentMethod selectMethod(Long owner, CashFlowInput input) {
        return paymentMethods.resolve(owner, input.paymentMethodId(), true,
                input.kind() == CashFlowKindValue.INCOME ? com.danielhw99.paymentmethod.api.PaymentMethodDirection.INCOME : com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE);
    }
    public static CashFlowResponse response(MonthlyCashFlow record) {
        return new CashFlowResponse(new ApiId(record.getId()), record.getOccurredOn(), record.getOccurredTime(),
                record.getTitle(), record.getAmount(), CashFlowKindValue.fromEntity(record.getKind()), record.getPaymentMethod() == null ? null : new ApiId(record.getPaymentMethod().getId()));
    }
}
