package com.danielhw99.paymentmethod;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.paymentmethod.entity.PaymentMethod;
import com.danielhw99.paymentmethod.repository.PaymentMethodRepository;
import com.danielhw99.paymentmethod.service.PaymentMethodService;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

class PaymentMethodServiceTest {
    final UserRepository users = mock(UserRepository.class);
    final PaymentMethodRepository methods = mock(PaymentMethodRepository.class);
    final PaymentMethodService service = new PaymentMethodService(methods, users);
    User owner;

    @BeforeEach void setup() {
        owner = new User("owner@example.com", "owner@example.com", "Owner", "hash", "v1", LocalDateTime.now());
        ReflectionTestUtils.setField(owner, "id", 7L);
        when(users.findWithLockingById(7L)).thenReturn(Optional.of(owner));
    }

    @AfterEach void clearSecurity() { SecurityContextHolder.clearContext(); }

    @Test void creationTrimsUnicodeSpaceAndNormalizesKeyAfterOwnerLock() {
        when(methods.saveAndFlush(any())).thenAnswer(call -> {
            PaymentMethod value = call.getArgument(0);
            assertThat(value.getName()).isEqualTo("My  Card");
            assertThat(value.getNameKey()).isEqualTo("my  card");
            assertThat(value.getUser()).isSameAs(owner);
            ReflectionTestUtils.setField(value, "id", 10L);
            return value;
        });
        assertThat(service.createOrReuse(7L, "\u00a0 My  Card \u2003").id().value()).isEqualTo(10L);
        var order = inOrder(users, methods);
        order.verify(users).findWithLockingById(7L);
        order.verify(methods).findByUser_IdAndDirectionAndNameKey(7L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "my  card");
    }

    @Test void duplicateCreateReusesExistingIdAndStoredName() {
        PaymentMethod existing = method(10L, "My Card", "my card");
        when(methods.findByUser_IdAndDirectionAndNameKey(7L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "my card")).thenReturn(Optional.of(existing));
        assertThat(service.createOrReuse(7L, " MY CARD ").name()).isEqualTo("My Card");
        verify(methods, never()).saveAndFlush(any());
    }

    @Test void renamePreservesIdAndRejectsAnotherItemsNameWithoutMutation() {
        PaymentMethod current = method(10L, "신용카드", "신용카드");
        when(methods.findByIdAndUser_Id(10L, 7L)).thenReturn(Optional.of(current));
        assertThat(service.update(7L, 10L, " Card ").id().value()).isEqualTo(10L);
        assertThat(current.getNameKey()).isEqualTo("card");
        when(methods.findByUser_IdAndDirectionAndNameKey(7L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "cash")).thenReturn(Optional.of(method(11L, "Cash", "cash")));
        ApiException error = catchThrowableOfType(ApiException.class, () -> service.update(7L, 10L, "CASH"));
        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.CONFLICT);
        assertThat(error.getFieldErrors()).singleElement().extracting("field").isEqualTo("name");
        assertThat(current.getName()).isEqualTo("Card");
    }

    @Test void ownNameCanBeSavedAgainAndForeignOrMissingIdIsNotFound() {
        PaymentMethod current = method(10L, "Card", "card");
        when(methods.findByIdAndUser_Id(10L, 7L)).thenReturn(Optional.of(current));
        when(methods.findByUser_IdAndDirectionAndNameKey(7L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE, "card")).thenReturn(Optional.of(current));
        assertThat(service.update(7L, 10L, "CARD").name()).isEqualTo("CARD");
        assertThatThrownBy(() -> service.update(7L, 99L, "Other"))
                .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test void blankOversizedAndExpandedKeysHaveNameFieldErrors() {
        for (String value : new String[] {null, "", "\u00a0\u2003", "a".repeat(101), "İ".repeat(100)}) {
            ApiException error = catchThrowableOfType(ApiException.class, () -> service.createOrReuse(7L, value));
            assertThat(error.getErrorCode()).isEqualTo(ErrorCode.VALIDATION);
            assertThat(error.getFieldErrors()).singleElement().extracting("field").isEqualTo("name");
        }
        verifyNoInteractions(methods);
    }

    @Test void supplementaryCharactersUseCodePointLimit() {
        when(methods.saveAndFlush(any())).thenAnswer(call -> {
            PaymentMethod value = call.getArgument(0);
            ReflectionTestUtils.setField(value, "id", 10L);
            return value;
        });
        assertThat(service.createOrReuse(7L, "💳".repeat(100)).name()).isEqualTo("💳".repeat(100));
    }

    @Test void listingDoesNotCreateDefaultsAndKeepsRepositoryOrder() {
        when(methods.findByUser_IdAndDirectionOrderByNameAscIdAsc(7L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE)).thenReturn(List.of(method(10L, "A", "a"), method(11L, "B", "b")));
        assertThat(service.list(7L)).extracting(value -> value.name()).containsExactly("A", "B");
        verifyNoInteractions(users);
        verify(methods, never()).saveAndFlush(any());
    }

    @Test void deletedAccountAndStaleSessionCannotWrite() {
        when(users.findWithLockingById(7L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.createOrReuse(7L, "Cash"))
                .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.UNAUTHENTICATED);
        when(users.findWithLockingById(7L)).thenReturn(Optional.of(owner));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthPrincipal(7L, "owner@example.com", "Owner", 1L), null, List.of()));
        assertThatThrownBy(() -> service.createOrReuse(7L, "Cash"))
                .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.UNAUTHENTICATED);
        verifyNoInteractions(methods);
    }

    @Test void deletionLocksOwnerThenDeletesOnlyOwnedMethodAndFlushes() {
        PaymentMethod current = method(10L, "Cash", "cash");
        when(methods.findByIdAndUser_Id(10L, 7L)).thenReturn(Optional.of(current));
        service.delete(7L, 10L);
        var order = inOrder(users, methods);
        order.verify(users).findWithLockingById(7L);
        order.verify(methods).findByIdAndUser_Id(10L, 7L);
        order.verify(methods).delete(current);
        order.verify(methods).flush();
    }

    @Test void deletionOfForeignMissingOrAlreadyDeletedMethodIsNotFound() {
        assertThatThrownBy(() -> service.delete(7L, 99L))
                .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.NOT_FOUND);
        verify(methods, never()).delete(any());
    }

    @Test void deletionRejectsInvalidIdAndInactiveAccount() {
        assertThatThrownBy(() -> service.delete(7L, 0L))
                .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.VALIDATION);
        when(users.findWithLockingById(7L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete(7L, 10L))
                .isInstanceOf(ApiException.class).extracting("errorCode").isEqualTo(ErrorCode.UNAUTHENTICATED);
        verifyNoInteractions(methods);
    }

    private PaymentMethod method(Long id, String name, String key) {
        PaymentMethod value = new PaymentMethod(owner, name, key);
        ReflectionTestUtils.setField(value, "id", id);
        return value;
    }
}
