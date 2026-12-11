package com.danielhw99.user.email;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
@Entity @Table(name="email_change_notifications")
public class EmailChangeNotification {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
 @Column(name="user_id",nullable=false) Long userId;
 @Column(nullable=false,length=254) String recipient;
 @Column(name="created_at",nullable=false,columnDefinition="datetime(6)") Instant createdAt;
 @Column(name="next_attempt_at",nullable=false,columnDefinition="datetime(6)") Instant nextAttemptAt;
 @Column(nullable=false) int attempts;
 protected EmailChangeNotification() { }
 EmailChangeNotification(Long userId,String recipient,Instant now){this.userId=userId;this.recipient=recipient;createdAt=now;nextAttemptAt=now;}
}
