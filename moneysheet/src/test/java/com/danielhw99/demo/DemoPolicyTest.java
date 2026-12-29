package com.danielhw99.demo;

import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DemoPolicyTest {
    @Test void readsLatestDecisionAndPropagatesDatabaseErrors() {
        var repository = mock(DemoAccountRepository.class);
        var policy = new DemoPolicy(repository);
        when(repository.changesAllowed(7L)).thenReturn(true, false).thenThrow(new IllegalStateException());
        policy.requireAllowed(7L);
        assertThatThrownBy(() -> policy.requireAllowed(7L)).isInstanceOf(ApiException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.DEMO_ACCOUNT_PROTECTED);
        assertThatThrownBy(() -> policy.requireAllowed(7L)).isInstanceOf(IllegalStateException.class);
    }
}
