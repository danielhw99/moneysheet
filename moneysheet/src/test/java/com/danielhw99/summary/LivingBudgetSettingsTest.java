package com.danielhw99.summary;

import static org.assertj.core.api.Assertions.*;
import java.time.Clock;
import java.time.YearMonth;
import java.math.BigDecimal;
import com.danielhw99.budget.entity.LivingBudgetPaymentMode;
import com.danielhw99.budget.service.BudgetCalendar;
import com.danielhw99.summary.service.SummaryCalculator;
import com.danielhw99.summary.service.SummaryFacts.LivingBudget;
import com.danielhw99.summary.service.SummaryFacts.Ledger;
import org.junit.jupiter.api.Test;

class LivingBudgetSettingsTest {
    final SummaryCalculator calculator = new SummaryCalculator(new BudgetCalendar(Clock.systemUTC()));
    @Test void zeroLivingBudgetCannotBeUsedAsACompletedBudget() {
        LivingBudget livingBudget = new LivingBudget(0, 11000, 11000);
        assertThatThrownBy(()->calculator.daily(YearMonth.of(2026,11).atDay(2),livingBudget,Ledger.empty())).isInstanceOf(com.danielhw99.common.error.ApiException.class);
    }
    @Test void monthStartPaysAllButDailyFreeStillReceivesOnlyTodaysLivingBudget() {
        for (YearMonth month : new YearMonth[]{YearMonth.of(2026,11),YearMonth.of(2028,2)}) {
            LivingBudget livingBudget = new LivingBudget(LivingBudgetPaymentMode.MONTH_START,11000L,11000L,11000L);
            for(int day : new int[]{1,11,12,21,22,month.lengthOfMonth()}) {
                var result=calculator.daily(month.atDay(day),livingBudget,Ledger.empty());
                assertThat(result.freeBalance()).isEqualTo(day*11000L);
                assertThat(result.remainingLivingBudget()).isEqualTo((month.lengthOfMonth()-day)*11000L);
                assertThat(result.mainBalance()).isEqualTo(month.lengthOfMonth()*11000L);
            }
        }
    }
}
