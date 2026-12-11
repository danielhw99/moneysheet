package com.danielhw99.user.email;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name="email_change_verifications")
public class EmailChangeVerification {
 @Id @Column(name="user_id") Long userId;
 @Column(name="new_email_key",nullable=false,length=254) String newEmail;
 @Column(name="previous_email_key",nullable=false,length=254) String previousEmail;
 @Column(name="session_version",nullable=false) long sessionVersion;
 @Column(name="challenge_id",length=36) String challengeId;
 @Column(name="code_hash",length=255) String codeHash;
 @Column(name="proof_hash",length=64) String proofHash;
 @Column(name="expires_at",columnDefinition="datetime(6)") Instant expiresAt;
 @Column(name="proof_expires_at",columnDefinition="datetime(6)") Instant proofExpiresAt;
 @Column(name="sent_at",columnDefinition="datetime(6)") Instant sentAt;
 @Column(name="window_started_at",columnDefinition="datetime(6)") Instant windowStartedAt;
 @Column(nullable=false) int requestCount;
 @Column(nullable=false) int attempts;
 @Column(nullable=false) boolean consumed;
 protected EmailChangeVerification() { }
 EmailChangeVerification(Long userId){this.userId=userId;}
}
