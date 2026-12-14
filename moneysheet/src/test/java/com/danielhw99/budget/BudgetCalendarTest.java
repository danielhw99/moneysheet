package com.danielhw99.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;

import com.danielhw99.budget.service.BudgetCalendar;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

class BudgetCalendarTest {
    @Test void seoulMonthWinsAtUtcMonthBoundary() {
        var calendar = new BudgetCalendar(Clock.fixed(Instant.parse("2026-10-31T15:30:00Z"), ZoneOffset.UTC));
        assertThat(calendar.currentMonth()).isEqualTo(YearMonth.of(2026, 11));
        assertThatThrownBy(() -> calendar.requireWritable(YearMonth.of(2026, 10)))
                .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.BUDGET_READ_ONLY);
        assertThatThrownBy(() -> calendar.requireWritable(YearMonth.of(2026, 12)))
                .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.FUTURE_MONTH_NOT_ALLOWED);
    }

    @Test void installmentTotalsUseActualWeekdaysAndMonthEnd() {
        var calendar = new BudgetCalendar(Clock.systemUTC());
        assertThat(calendar.livingBudgetInstallments(YearMonth.of(2026, 2), 10, 20, 30))
                .containsExactly(150L, 130L, 120L);
    }
    @Test void allMonthLengthsAndPartialStartsPreserveDailySumsAndDistribution() {
        var calendar=new BudgetCalendar(Clock.systemUTC());
        for(var month:java.util.List.of(YearMonth.of(2026,2),YearMonth.of(2028,2),YearMonth.of(2026,4),YearMonth.of(2026,12))) {
            for(int first:java.util.List.of(1,14,month.lengthOfMonth())) {
                var start=month.atDay(first);
                long expected=0L;
                for(int day=first;day<=month.lengthOfMonth();day++) {
                    expected+=switch(month.atDay(day).getDayOfWeek()) { case SATURDAY -> 200L; case SUNDAY -> 300L; default -> 100L; };
                }
                var split=calendar.livingBudgetInstallments(month,com.danielhw99.budget.entity.LivingBudgetPaymentMode.THREE_INSTALLMENTS,100L,200L,300L,start);
                assertThat(split.stream().mapToLong(Long::longValue).sum()).isEqualTo(expected);
                assertThat(calendar.livingBudgetInstallments(month,com.danielhw99.budget.entity.LivingBudgetPaymentMode.MONTH_START,100L,200L,300L,start))
                        .containsExactly(expected,0L,0L);
            }
        }
    }
}
