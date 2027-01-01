package com.danielhw99.user.entity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.danielhw99.paymentmethod.entity.PaymentMethod;
import jakarta.persistence.CascadeType;
import jakarta.persistence.OneToMany;

import com.danielhw99.common.persistence.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class User extends BaseEntity {

    // ActiveAccount loads these credentials; remove them in the persistence context before their owner.
    @jakarta.persistence.OneToMany(mappedBy="user", cascade=CascadeType.REMOVE)
    private java.util.Set<com.danielhw99.auth.remember.RememberLoginToken> rememberLogins = new java.util.HashSet<>();

    // Invoked inside a transaction only after this user's write lock has been acquired.
    public boolean hasActiveRememberLogin(String selector,java.time.Instant now) {
        return rememberLogins.stream().anyMatch(token ->
                java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(token.getSelector()).equals(selector)
                && token.active(now,sessionVersion));
    }

    @Column(name = "payment_methods_initialized", nullable = false)
    private boolean paymentMethodsInitialized;

    @OneToMany(mappedBy = "user", cascade = CascadeType.PERSIST)
    private List<PaymentMethod> paymentMethods = new ArrayList<>();

    // Signup uses a new user. Existing users must hold the user write lock.
    public void initializePaymentMethods() {
        if (paymentMethodsInitialized) return;
        for (String name : List.of("신용카드", "체크카드", "현금")) {
            paymentMethods.add(new PaymentMethod(this, name, name));
        }
        for (String name : List.of("체크카드", "계좌이체", "현금")) {
            paymentMethods.add(new PaymentMethod(this, name, name, com.danielhw99.paymentmethod.api.PaymentMethodDirection.INCOME));
        }
        paymentMethodsInitialized = true;
    }

    public boolean isPaymentMethodsInitialized() { return paymentMethodsInitialized; }
    public List<PaymentMethod> getPaymentMethods() { return List.copyOf(paymentMethods); }

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "email_key", nullable = false, length = 254)
    private String emailKey;

    @Column(name = "nickname", nullable = false, length = 50)
    private String nickname;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @Column(name = "privacy_policy_version", nullable = false, length = 50)
    private String privacyPolicyVersion;

    @Column(name = "privacy_agreed_at", nullable = false, columnDefinition = "datetime(6)")
    private LocalDateTime privacyAgreedDate;

    @Column(name = "terms_version", length = 50)
    private String termsVersion;

    @Column(name = "terms_agreed_at", columnDefinition = "datetime(6)")
    private LocalDateTime termsAgreedDate;

    @Column(name = "age_confirmed")
    private Boolean ageConfirmed;

    @Column(name = "age_confirmed_at", columnDefinition = "datetime(6)")
    private LocalDateTime ageConfirmedDate;

    public String getTermsVersion() { return termsVersion; }
    public LocalDateTime getTermsAgreedDate() { return termsAgreedDate; }
    public Boolean getAgeConfirmed() { return ageConfirmed; }
    public LocalDateTime getAgeConfirmedDate() { return ageConfirmedDate; }

    // Only invoked after explicit signup consent validation; legacy users stay unknown.
    public void recordSignupConfirmations(String version, LocalDateTime confirmedDate) {
        termsVersion = java.util.Objects.requireNonNull(version);
        termsAgreedDate = java.util.Objects.requireNonNull(confirmedDate);
        ageConfirmed = true;
        ageConfirmedDate = confirmedDate;
    }

    @Column(name = "session_version", nullable = false)
    private long sessionVersion;

    @Column(name = "avatar_version", length = 32)
    private String avatarVersion;

    public String getAvatarVersion() { return avatarVersion; }
    public void setAvatarVersion(String version) { avatarVersion = version; }

    @Column(name="email_verified",nullable=false)
    private boolean emailVerified;
    public boolean isEmailVerified(){return emailVerified;}
    public void verifyEmail(){emailVerified=true;}

    // Only after authenticated ownership and a purpose-bound new-email proof.
    public void changeEmail(String emailKey) {
        this.email = emailKey;
        this.emailKey = emailKey;
        this.emailVerified = true;
        invalidateSessions();
    }

    public boolean hasPassword() { return passwordHash != null; }
    public void invalidateSessions() { sessionVersion = Math.incrementExact(sessionVersion); }

    public long getSessionVersion() { return sessionVersion; }
    public void rename(String nickname) { this.nickname = nickname; }
    public void changePassword(String hash) { passwordHash = hash; sessionVersion = Math.incrementExact(sessionVersion); }

    protected User() {
    }

    public User(
            String email,
            String emailKey,
            String nickname,
            String passwordHash,
            String privacyPolicyVersion,
            LocalDateTime privacyAgreedDate) {
        this.email = email;
        this.emailKey = emailKey;
        this.nickname = nickname;
        this.passwordHash = passwordHash;
        this.privacyPolicyVersion = privacyPolicyVersion;
        this.privacyAgreedDate = privacyAgreedDate;
    }

    public String getEmail() {
        return email;
    }

    public String getEmailKey() {
        return emailKey;
    }

    public String getNickname() {
        return nickname;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getPrivacyPolicyVersion() {
        return privacyPolicyVersion;
    }

    public LocalDateTime getPrivacyAgreedDate() {
        return privacyAgreedDate;
    }
}
