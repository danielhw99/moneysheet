package com.danielhw99.paymentmethod.service;

import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.paymentmethod.entity.PaymentMethod;
import com.danielhw99.paymentmethod.repository.PaymentMethodRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PaymentMethodSelection {
    private final PaymentMethodRepository methods;
    private final boolean required;

    public PaymentMethodSelection(PaymentMethodRepository methods,
            @Value("${moneysheet.payment-methods.required:true}") boolean required) {
        this.methods = methods;
        this.required = required;
    }

    // Record writers already hold the owner's write lock for this transaction.
    public PaymentMethod resolve(Long owner, ApiId id, boolean mandatory) {
        if (id == null) {
            if (mandatory && required) {
                throw new ApiException(ErrorCode.VALIDATION, "paymentMethodId", "결제수단을 선택해 주세요.");
            }
            return null;
        }
        return methods.findByIdAndUser_Id(id.value(), owner)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }
}
