package com.danielhw99.paymentmethod.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record PaymentMethodNameInput(
        @NotBlank @Schema(minLength = 1, maxLength = 100, description = "앞뒤 공백을 제거한 결제수단 이름") String name) {
}
