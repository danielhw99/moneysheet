package com.danielhw99.paymentmethod.service;

import java.util.List;
import java.util.Locale;
import com.danielhw99.auth.security.ActiveAccount;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.paymentmethod.api.PaymentMethodResponse;
import com.danielhw99.paymentmethod.entity.PaymentMethod;
import com.danielhw99.paymentmethod.repository.PaymentMethodRepository;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentMethodService {
    private final PaymentMethodRepository methods;
    private final UserRepository users;

    public PaymentMethodService(PaymentMethodRepository methods, UserRepository users) {
        this.methods = methods;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<PaymentMethodResponse> list(Long userId) {
        return methods.findByUser_IdOrderByNameAscIdAsc(userId).stream()
                .map(PaymentMethodResponse::from).toList();
    }

    @Transactional
    public PaymentMethodResponse createOrReuse(Long userId, String rawName) {
        String name = validatedName(rawName);
        String key = name.toLowerCase(Locale.ROOT);
        User owner = lockOwner(userId);
        // All writes share the owner lock, so concurrent requests reuse the committed row.
        var existing = methods.findByUser_IdAndNameKey(userId, key);
        if (existing.isPresent()) return PaymentMethodResponse.from(existing.get());
        return PaymentMethodResponse.from(methods.saveAndFlush(new PaymentMethod(owner, name, key)));
    }

    @Transactional
    public PaymentMethodResponse update(Long userId, Long id, String rawName) {
        lockOwner(userId);
        if (id == null || id < 1) throw new ApiException(ErrorCode.VALIDATION);
        PaymentMethod current = methods.findByIdAndUser_Id(id, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        String name = validatedName(rawName);
        String key = name.toLowerCase(Locale.ROOT);
        var duplicate = methods.findByUser_IdAndNameKey(userId, key);
        if (duplicate.isPresent() && !duplicate.get().getId().equals(id)) {
            throw new ApiException(ErrorCode.CONFLICT, "name", "이미 사용 중인 이름입니다.");
        }
        current.rename(name, key);
        methods.flush();
        return PaymentMethodResponse.from(current);
    }

    private User lockOwner(Long userId) {
        return ActiveAccount.requireCurrent(users.findWithLockingById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED)));
    }

    private String validatedName(String raw) {
        if (raw == null) throw invalidName();
        int start = 0;
        int end = raw.length();
        while (start < end) {
            int point = raw.codePointAt(start);
            if (!Character.isWhitespace(point) && !Character.isSpaceChar(point)) break;
            start += Character.charCount(point);
        }
        while (end > start) {
            int point = raw.codePointBefore(end);
            if (!Character.isWhitespace(point) && !Character.isSpaceChar(point)) break;
            end -= Character.charCount(point);
        }
        String name = raw.substring(start, end);
        String key = name.toLowerCase(Locale.ROOT);
        if (name.isBlank() || name.codePointCount(0, name.length()) > 100
                || key.codePointCount(0, key.length()) > 100) throw invalidName();
        return name;
    }

    private ApiException invalidName() {
        return new ApiException(ErrorCode.VALIDATION, "name", "이름을 1~100자로 입력해주세요.");
    }
}
