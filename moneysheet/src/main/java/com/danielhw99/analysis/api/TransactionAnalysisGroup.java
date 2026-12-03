package com.danielhw99.analysis.api;

import com.danielhw99.common.api.ApiEnum;
import com.fasterxml.jackson.annotation.JsonCreator;

public enum TransactionAnalysisGroup implements ApiEnum {
    CATEGORY("category"), PAYMENT_METHOD("paymentMethod");
    private final String value;
    TransactionAnalysisGroup(String value) { this.value=value; }
    @Override public String getValue() { return value; }
    @JsonCreator public static TransactionAnalysisGroup fromValue(String value) { return ApiEnum.fromValue(TransactionAnalysisGroup.class,value); }
}
