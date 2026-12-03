package com.danielhw99.paymentmethod.api;

import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public record PaymentMethodsResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PaymentMethodResponse> items) {
}
