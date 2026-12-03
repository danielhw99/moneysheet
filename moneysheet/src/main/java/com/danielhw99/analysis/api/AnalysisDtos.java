package com.danielhw99.analysis.api;

import java.time.YearMonth;
import java.util.List;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.summary.api.SummaryDtos;
import io.swagger.v3.oas.annotations.media.Schema;

public final class AnalysisDtos {
    private AnalysisDtos() {}
    @Schema(name="AnalysisMonth",requiredProperties={"month","status"})
    public record Month(YearMonth month,@Schema(allowableValues={"draft","ready"}) String status) {}
    @Schema(name="AnalysisMonths",requiredProperties={"items"})
    public record Months(List<Month> items) {}
    @Schema(name="AnalysisGroup",requiredProperties={"id","name","amount"})
    public record Group(@Schema(nullable=true,requiredMode=Schema.RequiredMode.REQUIRED) ApiId id,String name,
            @Schema(minimum="0",maximum="9007199254740991") long amount) {}
    @Schema(name="AnalysisPaymentUsage",requiredProperties={"transactionExpense","fixedPaid","total","rows"})
    public record PaymentUsage(@Schema(minimum="0",maximum="9007199254740991") long transactionExpense,
            @Schema(minimum="0",maximum="9007199254740991") long fixedPaid,
            @Schema(minimum="0",maximum="9007199254740991") long total,List<Group> rows) {}
    @Schema(name="MonthlyAnalysis",requiredProperties={"month","budgetSummary","paymentUsage"})
    public record Overview(YearMonth month,SummaryDtos.Monthly budgetSummary,PaymentUsage paymentUsage) {}

    @Schema(name="TransactionAnalysis",requiredProperties={"month","direction","groupBy","total","rows"})
    public record Transactions(YearMonth month,com.danielhw99.transaction.api.TransactionDirectionValue direction,
            TransactionAnalysisGroup groupBy,@Schema(minimum="0",maximum="9007199254740991") long total,List<Group> rows) {}
    @Schema(name="FixedAnalysisGroup",requiredProperties={"id","name","amount","budget","remaining"})
    public record FixedGroup(@Schema(nullable=true,requiredMode=Schema.RequiredMode.REQUIRED) ApiId id,String name,
            @Schema(minimum="0",maximum="9007199254740991") long amount,
            @Schema(nullable=true,minimum="0",maximum="9007199254740991",requiredMode=Schema.RequiredMode.REQUIRED) Long budget,
            @Schema(nullable=true,minimum="0",maximum="9007199254740991",requiredMode=Schema.RequiredMode.REQUIRED) Long remaining) {}
    @Schema(name="FixedPaymentAnalysis",requiredProperties={"month","groupBy","budgetTotal","paidTotal","remainingTotal","rows"})
    public record FixedPayments(YearMonth month,FixedAnalysisGroup groupBy,
            @Schema(minimum="0",maximum="9007199254740991") long budgetTotal,
            @Schema(minimum="0",maximum="9007199254740991") long paidTotal,
            @Schema(minimum="0",maximum="9007199254740991") long remainingTotal,List<FixedGroup> rows) {}
}
