package com.danielhw99.paymentmethod;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDateTime;

import com.danielhw99.auth.dto.SignupInput;
import com.danielhw99.auth.email.EmailVerificationService;
import com.danielhw99.auth.service.PasswordPolicy;
import com.danielhw99.auth.service.SignupService;
import com.danielhw99.paymentmethod.entity.PaymentMethod;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class PaymentMethodInitializationTest {
    @Test
    void signupCreatesDefaultsBeforeSavingTheUser() {
        UserRepository users = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode(any())).thenReturn("encoded");
        when(users.saveAndFlush(any())).thenAnswer(call -> {
            User user = call.getArgument(0);
            assertThat(user.isPaymentMethodsInitialized()).isTrue();
            assertThat(user.getPaymentMethods()).extracting(PaymentMethod::getName)
                    .containsExactly("신용카드", "체크카드", "현금", "체크카드", "계좌이체", "현금");
            assertThat(user.getPaymentMethods()).allSatisfy(method -> assertThat(method.getUser()).isSameAs(user));
            ReflectionTestUtils.setField(user, "id", 1L);
            return user;
        });
        SignupService service = new SignupService(users, encoder, new PasswordPolicy(), Clock.systemUTC(),
                "2026-12-01", "2026-12-01", mock(EmailVerificationService.class));
        assertThat(service.signup(new SignupInput("payment@example.com", "Payment", "secure password!",
                "2026-12-01", true, null, "2026-12-01", true, true)).email()).isEqualTo("payment@example.com");
    }

    @Test
    void repeatedInitializationPreservesRenamedDefaultAndDoesNotReseed() {
        User user = new User("once@example.com", "once@example.com", "Once", "hash", "v1", LocalDateTime.now());
        assertThat(user.isPaymentMethodsInitialized()).isFalse();
        user.initializePaymentMethods();
        PaymentMethod credit = user.getPaymentMethods().getFirst();
        credit.rename("현대 신용카드", "현대 신용카드");
        user.initializePaymentMethods();
        assertThat(user.getPaymentMethods()).hasSize(6).extracting(PaymentMethod::getName)
                .containsExactly("현대 신용카드", "체크카드", "현금", "체크카드", "계좌이체", "현금");
        assertThat(user.getPaymentMethods().getFirst()).isSameAs(credit);
    }

    @Test
    void initializedLegacyAccountDoesNotRecreateDefaultsFromNames() {
        User user = new User("legacy@example.com", "legacy@example.com", "Legacy", "hash", "v1", LocalDateTime.now());
        ReflectionTestUtils.setField(user, "paymentMethodsInitialized", true);
        user.initializePaymentMethods();
        assertThat(user.getPaymentMethods()).isEmpty();
    }
}
