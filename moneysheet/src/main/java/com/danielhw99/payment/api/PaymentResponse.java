package com.danielhw99.payment.api;
import java.time.LocalDate;
import java.time.LocalTime;
import com.danielhw99.common.api.ApiId;
import io.swagger.v3.oas.annotations.media.Schema;
@Schema(requiredProperties={"id","date","time","title","amount","budgetItemId","paymentMethodId"})
public record PaymentResponse(ApiId id, LocalDate date, LocalTime time, String title,
        @Schema(minimum="1",maximum="9999999999") long amount, ApiId budgetItemId,
        @Schema(nullable=true,requiredMode=Schema.RequiredMode.REQUIRED) ApiId paymentMethodId) {}
