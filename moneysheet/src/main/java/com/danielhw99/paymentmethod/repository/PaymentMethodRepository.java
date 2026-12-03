package com.danielhw99.paymentmethod.repository;

import java.util.List;
import java.util.Optional;
import com.danielhw99.paymentmethod.entity.PaymentMethod;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentMethodRepository extends JpaRepository<PaymentMethod, Long> {
    List<PaymentMethod> findByUser_IdAndDirectionOrderByNameAscIdAsc(Long userId, com.danielhw99.paymentmethod.api.PaymentMethodDirection direction);
    Optional<PaymentMethod> findByUser_IdAndDirectionAndNameKey(Long userId, com.danielhw99.paymentmethod.api.PaymentMethodDirection direction, String nameKey);
    List<PaymentMethod> findByUser_IdOrderByNameAscIdAsc(Long userId);
    Optional<PaymentMethod> findByIdAndUser_Id(Long id, Long userId);
}
