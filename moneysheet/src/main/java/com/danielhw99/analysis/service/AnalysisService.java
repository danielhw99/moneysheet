package com.danielhw99.analysis.service;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import com.danielhw99.analysis.api.AnalysisDtos;
import com.danielhw99.analysis.repository.AnalysisQueries;
import com.danielhw99.analysis.repository.AnalysisQueries.RawGroup;
import com.danielhw99.budget.entity.BudgetSetupStatus;
import com.danielhw99.budget.repository.MonthlyBudgetRepository;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.summary.service.SummaryService;
import com.danielhw99.transaction.api.TransactionDirectionValue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class AnalysisService {
    private static final long MAX_AMOUNT=9_007_199_254_740_991L;
    private final AnalysisQueries queries;
    private final MonthlyBudgetRepository budgets;
    private final SummaryService summaries;
    public AnalysisService(AnalysisQueries queries,MonthlyBudgetRepository budgets,SummaryService summaries) {
        this.queries=queries;this.budgets=budgets;this.summaries=summaries;
    }
    public AnalysisDtos.Months months(Long owner) {
        return new AnalysisDtos.Months(queries.months(owner).stream().map(row->new AnalysisDtos.Month(row.month(),row.status())).toList());
    }
    public AnalysisDtos.Overview overview(Long owner,YearMonth month) {
        Long budget=ready(owner,month);
        var transactions=groups(queries.transactionMethods(owner,budget,month,TransactionDirectionValue.EXPENSE),"미지정");
        var payments=groups(queries.fixedMethods(owner,budget,month),"미지정");
        var merged=new HashMap<Long,AnalysisDtos.Group>();
        for(var source:List.of(transactions,payments)) for(var group:source) {
            Long key=group.id()==null?null:group.id().value();
            merged.merge(key,group,(a,b)->new AnalysisDtos.Group(a.id(),a.name(),add(a.amount(),b.amount())));
        }
        var rows=sort(merged.values().stream().toList());
        long transactionTotal=total(transactions),fixedTotal=total(payments);
        return new AnalysisDtos.Overview(month,summaries.monthly(owner,month),
                new AnalysisDtos.PaymentUsage(transactionTotal,fixedTotal,add(transactionTotal,fixedTotal),rows));
    }
    private Long ready(Long owner,YearMonth month) {
        var budget=budgets.findByUser_IdAndMonthStart(owner,month.atDay(1)).orElseThrow(()->new ApiException(ErrorCode.BUDGET_NOT_READY));
        if(budget.getSetupStatus()!=BudgetSetupStatus.READY) throw new ApiException(ErrorCode.BUDGET_NOT_READY);
        return budget.getId();
    }
    private List<AnalysisDtos.Group> groups(List<RawGroup> values,String missing) {
        return sort(values.stream().map(row->new AnalysisDtos.Group(row.id()==null?null:new ApiId(row.id()),row.id()==null?missing:row.name(),amount(row.amount()))).toList());
    }
    private List<AnalysisDtos.Group> sort(List<AnalysisDtos.Group> groups) {
        return groups.stream().sorted(Comparator.comparingLong(AnalysisDtos.Group::amount).reversed()
                .thenComparing(row->row.id()==null?null:row.id().value(),Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }
    private long total(List<AnalysisDtos.Group> groups) {
        long value=0;for(var group:groups)value=add(value,group.amount());return value;
    }
    private long add(long first,long second) { return amount(BigDecimal.valueOf(first).add(BigDecimal.valueOf(second))); }
    private long amount(BigDecimal value) {
        if(value==null || value.signum()<0 || value.compareTo(BigDecimal.valueOf(MAX_AMOUNT))>0)throw new ApiException(ErrorCode.AMOUNT_RANGE_EXCEEDED);
        try{return value.longValueExact();}catch(ArithmeticException invalid){throw new ApiException(ErrorCode.AMOUNT_RANGE_EXCEEDED);}
    }
}
