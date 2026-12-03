package com.danielhw99.paymentmethod;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.Optional;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.paymentmethod.entity.PaymentMethod;
import com.danielhw99.paymentmethod.repository.PaymentMethodRepository;
import com.danielhw99.paymentmethod.service.PaymentMethodSelection;
import org.junit.jupiter.api.Test;

class PaymentMethodSelectionTest {
    final PaymentMethodRepository methods = mock(PaymentMethodRepository.class);

    @Test void requiredSelectionRejectsMissingWithFieldError() {
        var selection = new PaymentMethodSelection(methods, true);
        var error = catchThrowableOfType(ApiException.class, () -> selection.resolve(7L, null, true));
        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.VALIDATION);
        assertThat(error.getFieldErrors()).singleElement().extracting("field").isEqualTo("paymentMethodId");
        verifyNoInteractions(methods);
    }

    @Test void memoAndExplicitCompatibilityModePermitNoSelection() {
        assertThat(new PaymentMethodSelection(methods, true).resolve(7L, null, false)).isNull();
        assertThat(new PaymentMethodSelection(methods, false).resolve(7L, null, true)).isNull();
        verifyNoInteractions(methods);
    }

    @Test void providedSelectionAlwaysChecksOwnershipEvenForOptionalAndCompatibilityMode() {
        for (boolean required : new boolean[] {false, true}) {
            for (boolean mandatory : new boolean[] {false, true}) {
                var selection = new PaymentMethodSelection(methods, required);
                assertThatThrownBy(() -> selection.resolve(7L, new ApiId(10L), mandatory))
                        .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.NOT_FOUND);
            }
        }
    }

    @Test void ownedSelectionIsReturnedForPersistence() {
        PaymentMethod method = mock(PaymentMethod.class);
        when(method.getDirection()).thenReturn(com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE);
        when(methods.findByIdAndUser_Id(10L, 7L)).thenReturn(Optional.of(method));
        assertThat(new PaymentMethodSelection(methods, true).resolve(7L, new ApiId(10L), true)).isSameAs(method);
    }
    @Test void rejectsOppositeDirectionForAnOwnedMethod() {
        PaymentMethod method = mock(PaymentMethod.class);
        when(method.getDirection()).thenReturn(com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE);
        when(methods.findByIdAndUser_Id(10L, 7L)).thenReturn(Optional.of(method));
        assertThatThrownBy(() -> new PaymentMethodSelection(methods, true).resolve(7L, new ApiId(10L), true,
                com.danielhw99.paymentmethod.api.PaymentMethodDirection.INCOME))
                .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.VALIDATION);
    }
}
