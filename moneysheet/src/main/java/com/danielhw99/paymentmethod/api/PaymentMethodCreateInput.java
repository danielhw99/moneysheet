package com.danielhw99.paymentmethod.api;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
public record PaymentMethodCreateInput(@NotBlank String name, @NotNull PaymentMethodDirection direction) {}
