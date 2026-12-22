package com.danielhw99.auth.reset;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name="password_reset_challenges")
public class PasswordResetChallenge {
 @Id @Column(name="email_key",length=254) String emailKey;
 @Column(name="user_id") Long userId;
 @Column(name="session_version") Long sessionVersion;
 @Column(name="challenge_id",length=36) String challengeId;
 @Column(name="code_hash",length=255) String codeHash;
 @Column(name="proof_hash",length=64) String proofHash;
 @Column(name="expires_at",columnDefinition="datetime(6)") Instant expiresAt;
 @Column(name="sent_at",columnDefinition="datetime(6)") Instant sentAt;
 @Column(name="window_started_at",columnDefinition="datetime(6)") Instant windowStartedAt;
 @Column(name="request_count",nullable=false) int requestCount;
 @Column(nullable=false) int attempts;
 @Column(nullable=false) boolean consumed;
 protected PasswordResetChallenge() { }
 PasswordResetChallenge(String email){emailKey=email;}
}
