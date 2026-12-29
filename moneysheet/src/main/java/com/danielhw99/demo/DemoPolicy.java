package com.danielhw99.demo;

import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation = Propagation.MANDATORY)
public class DemoPolicy {
    private final DemoAccountRepository settings;

    public DemoPolicy(DemoAccountRepository settings) {
        this.settings = settings;
    }

    // Call after locking the same owner as the operation. Never cache across transactions.
    public boolean blocked(long owner) {
        return !settings.changesAllowed(owner);
    }

    public void requireAllowed(long owner) {
        if (blocked(owner)) throw new ApiException(ErrorCode.DEMO_ACCOUNT_PROTECTED);
    }
}
