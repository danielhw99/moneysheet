package com.danielhw99.analysis;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import com.danielhw99.analysis.repository.AnalysisQueries;
import com.danielhw99.analysis.repository.AnalysisQueries.RawGroup;
import com.danielhw99.analysis.service.AnalysisService;
import com.danielhw99.analysis.api.TransactionAnalysisGroup;
import com.danielhw99.analysis.api.FixedAnalysisGroup;
import com.danielhw99.analysis.repository.AnalysisQueries.RawFixed;
import com.danielhw99.budget.entity.MonthlyBudget;
import com.danielhw99.budget.entity.BudgetSetupStatus;
import com.danielhw99.budget.repository.MonthlyBudgetRepository;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.summary.service.SummaryService;
import com.danielhw99.summary.api.SummaryDtos;
import com.danielhw99.transaction.api.TransactionDirectionValue;
import org.junit.jupiter.api.Test;

class AnalysisServiceTest {
    final YearMonth month=YearMonth.of(2026,12);
    final AnalysisQueries queries=mock(AnalysisQueries.class);
    final MonthlyBudgetRepository budgets=mock(MonthlyBudgetRepository.class);
    final SummaryService summaries=mock(SummaryService.class);
    final AnalysisService service=new AnalysisService(queries,budgets,summaries);
    void ready() {
        var budget=mock(MonthlyBudget.class);
        when(budget.getId()).thenReturn(51L);when(budget.getSetupStatus()).thenReturn(BudgetSetupStatus.READY);
        when(budgets.findByUser_IdAndMonthStart(7L,month.atDay(1))).thenReturn(Optional.of(budget));
    }
    RawGroup group(Long id,String name,long amount) { return new RawGroup(id,name,BigDecimal.valueOf(amount)); }
    @Test void listsOnlyPersistedMonthsWithoutPreparingBudgets() {
        when(queries.months(7L)).thenReturn(List.of(new AnalysisQueries.MonthRow(month,"ready"),new AnalysisQueries.MonthRow(month.minusMonths(1),"draft")));
        assertThat(service.months(7L).items()).extracting(row->row.status()).containsExactly("ready","draft");
        verifyNoInteractions(budgets,summaries);
    }
    @Test void missingOrDraftMonthDoesNotReadFinancialRecordsOrWrite() {
        assertThatThrownBy(()->service.overview(7L,month)).isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.BUDGET_NOT_READY);
        var draft=mock(MonthlyBudget.class);when(draft.getSetupStatus()).thenReturn(BudgetSetupStatus.DRAFT);
        when(budgets.findByUser_IdAndMonthStart(7L,month.atDay(1))).thenReturn(Optional.of(draft));
        assertThatThrownBy(()->service.overview(7L,month)).isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.BUDGET_NOT_READY);
        verifyNoInteractions(queries,summaries);
        verify(budgets,never()).save(any());
    }
    @Test void overviewKeepsBudgetSummarySeparateAndMergesMethodsByIdIncludingNull() {
        ready();var summary=new SummaryDtos.Monthly(month,3000000,100000,650000,330000,980000,1080000,1920000,month.atDay(1));
        when(summaries.monthly(7L,month)).thenReturn(summary);
        when(queries.transactionMethods(7L,51L,month,TransactionDirectionValue.EXPENSE)).thenReturn(List.of(group(11L,"Card",250),group(null,null,20),group(12L,"Card",100)));
        when(queries.fixedMethods(7L,51L,month)).thenReturn(List.of(group(11L,"Card",200),group(null,null,30)));
        var result=service.overview(7L,month);
        assertThat(result.budgetSummary()).isSameAs(summary);
        assertThat(result.paymentUsage().transactionExpense()).isEqualTo(370);
        assertThat(result.paymentUsage().fixedPaid()).isEqualTo(230);
        assertThat(result.paymentUsage().total()).isEqualTo(600);
        assertThat(result.paymentUsage().rows()).extracting(row->row.amount()).containsExactly(450L,100L,50L);
        assertThat(result.paymentUsage().rows().getLast().name()).isEqualTo("미지정");
        verify(queries).transactionMethods(7L,51L,month,TransactionDirectionValue.EXPENSE);
    }
    @Test void overviewRejectsAggregateOverflowRatherThanRounding() {
        ready();when(queries.transactionMethods(7L,51L,month,TransactionDirectionValue.EXPENSE)).thenReturn(List.of(group(1L,"Card",9007199254740991L)));
        when(queries.fixedMethods(7L,51L,month)).thenReturn(List.of(group(1L,"Card",1)));
        assertThatThrownBy(()->service.overview(7L,month)).isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.AMOUNT_RANGE_EXCEEDED);
    }

    @Test void transactionBreakdownUsesDirectionAndGroupingAndOrdersEqualAmountsById() {
        ready();
        when(queries.transactionCategories(7L,51L,month,TransactionDirectionValue.INCOME)).thenReturn(List.of(
                group(null,null,100),group(9L,"Same",100),group(8L,"Same",100)));
        var result=service.transactions(7L,month,TransactionDirectionValue.INCOME,TransactionAnalysisGroup.CATEGORY);
        assertThat(result.total()).isEqualTo(300);
        assertThat(result.rows()).extracting(row->row.id()==null?null:row.id().value()).containsExactly(8L,9L,null);
        assertThat(result.rows().getLast().name()).isEqualTo("미분류");
        when(queries.transactionMethods(7L,51L,month,TransactionDirectionValue.EXPENSE)).thenReturn(List.of());
        assertThat(service.transactions(7L,month,TransactionDirectionValue.EXPENSE,TransactionAnalysisGroup.PAYMENT_METHOD).rows()).isEmpty();
    }
    @Test void fixedItemsIncludeUnpaidButMethodRowsDoNotInventBudgets() {
        ready();
        when(queries.fixedItems(7L,51L,month)).thenReturn(List.of(
                new RawFixed(2L,"Rent",new BigDecimal("300"),new BigDecimal("500")),
                new RawFixed(3L,"Phone",BigDecimal.ZERO,new BigDecimal("100"))));
        var result=service.fixedPayments(7L,month,FixedAnalysisGroup.BUDGET_ITEM);
        assertThat(result.budgetTotal()).isEqualTo(600);assertThat(result.paidTotal()).isEqualTo(300);
        assertThat(result.remainingTotal()).isEqualTo(300);
        assertThat(result.rows()).extracting(row->row.amount()).containsExactly(300L,0L);
        assertThat(result.rows().getLast().remaining()).isEqualTo(100);
        when(queries.fixedMethods(7L,51L,month)).thenReturn(List.of(group(null,null,300)));
        var methods=service.fixedPayments(7L,month,FixedAnalysisGroup.PAYMENT_METHOD);
        assertThat(methods.rows().getFirst().name()).isEqualTo("미지정");
        assertThat(methods.rows().getFirst().budget()).isNull();assertThat(methods.rows().getFirst().remaining()).isNull();
    }
    @Test void breakdownRejectsFractionalAndOverflowAggregates() {
        ready();
        when(queries.transactionCategories(7L,51L,month,TransactionDirectionValue.EXPENSE)).thenReturn(List.of(new RawGroup(1L,"Invalid",new BigDecimal("0.5"))));
        assertThatThrownBy(()->service.transactions(7L,month,TransactionDirectionValue.EXPENSE,TransactionAnalysisGroup.CATEGORY))
                .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.AMOUNT_RANGE_EXCEEDED);
        when(queries.fixedItems(7L,51L,month)).thenReturn(List.of(
                new RawFixed(1L,"A",BigDecimal.ZERO,new BigDecimal("9007199254740991")),
                new RawFixed(2L,"B",BigDecimal.ZERO,BigDecimal.ONE)));
        assertThatThrownBy(()->service.fixedPayments(7L,month,FixedAnalysisGroup.BUDGET_ITEM))
                .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.AMOUNT_RANGE_EXCEEDED);
    }
}
