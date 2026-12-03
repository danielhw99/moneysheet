package com.danielhw99.paymentmethod.entity;

import com.danielhw99.common.persistence.BaseEntity;
import com.danielhw99.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.danielhw99.paymentmethod.api.PaymentMethodDirection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "payment_methods", uniqueConstraints = @UniqueConstraint(
        name = "uq_payment_methods_name", columnNames = {"user_id", "direction", "name_key"}))
public class PaymentMethod extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "name_key", nullable = false, length = 100)
    private String nameKey;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "direction", nullable = false, length = 20)
    private PaymentMethodDirection direction;
    public PaymentMethodDirection getDirection() { return direction; }

    protected PaymentMethod() {
    }

    public PaymentMethod(User user, String name, String nameKey) {
        this(user, name, nameKey, PaymentMethodDirection.EXPENSE);
    }

    public PaymentMethod(User user, String name, String nameKey, PaymentMethodDirection direction) {
        this.direction = direction;
        this.user = user;
        this.name = name;
        this.nameKey = nameKey;
    }

    public User getUser() { return user; }
    public String getName() { return name; }
    public String getNameKey() { return nameKey; }

    public void rename(String name, String nameKey) {
        this.name = name;
        this.nameKey = nameKey;
    }
}
