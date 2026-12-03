package com.danielhw99.paymentmethod.service;

import com.danielhw99.common.api.ApiId;
import com.danielhw99.paymentmethod.api.PaymentMethodDirection;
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
        return resolve(owner, id, mandatory, PaymentMethodDirection.EXPENSE);
    }

    public PaymentMethod resolve(Long owner, ApiId id, boolean mandatory, PaymentMethodDirection direction) {
        if (id == null) {
            if (mandatory && required) {
                throw new ApiException(ErrorCode.VALIDATION, "paymentMethodId", "결제수단을 선택해 주세요.");
            }
            return null;
        }
        PaymentMethod method = methods.findByIdAndUser_Id(id.value(), owner)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (method.getDirection() != direction) throw new ApiException(ErrorCode.VALIDATION, "paymentMethodId", "입출금 방향에 맞는 방법을 선택해 주세요.");
        return method;
    }
}
