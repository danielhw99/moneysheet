package com.danielhw99.paymentmethod.api;

import com.danielhw99.common.api.ApiId;
import com.danielhw99.paymentmethod.entity.PaymentMethod;
import io.swagger.v3.oas.annotations.media.Schema;

public record PaymentMethodResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ApiId id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 100) String name) {
    public static PaymentMethodResponse from(PaymentMethod method) {
        return new PaymentMethodResponse(new ApiId(method.getId()), method.getName());
    }
}
