package com.danielhw99.paymentmethod.api;
import com.danielhw99.common.api.ApiEnum;
import com.fasterxml.jackson.annotation.JsonCreator;
public enum PaymentMethodDirection implements ApiEnum {
    INCOME("income"), EXPENSE("expense");
    private final String value;
    PaymentMethodDirection(String value) { this.value = value; }
    @Override public String getValue() { return value; }
    @JsonCreator public static PaymentMethodDirection fromValue(String value) {
        return ApiEnum.fromValue(PaymentMethodDirection.class, value);
    }
}
