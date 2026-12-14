package com.danielhw99.budget.entity;
import com.danielhw99.common.api.ApiEnum;
import com.fasterxml.jackson.annotation.JsonCreator;
public enum LivingBudgetPaymentMode implements ApiEnum {
    THREE_INSTALLMENTS("threeInstallments"), MONTH_START("monthStart");
    private final String value;
    LivingBudgetPaymentMode(String value) { this.value=value; }
    public String getValue() { return value; }
    @JsonCreator public static LivingBudgetPaymentMode parse(String value) { return ApiEnum.fromValue(LivingBudgetPaymentMode.class,value); }
}
