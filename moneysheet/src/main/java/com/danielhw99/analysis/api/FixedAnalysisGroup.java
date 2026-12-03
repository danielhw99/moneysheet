package com.danielhw99.analysis.api;

import com.danielhw99.common.api.ApiEnum;
import com.fasterxml.jackson.annotation.JsonCreator;

public enum FixedAnalysisGroup implements ApiEnum {
    BUDGET_ITEM("budgetItem"), PAYMENT_METHOD("paymentMethod");
    private final String value;
    FixedAnalysisGroup(String value) { this.value=value; }
    @Override public String getValue() { return value; }
    @JsonCreator public static FixedAnalysisGroup fromValue(String value) { return ApiEnum.fromValue(FixedAnalysisGroup.class,value); }
}
