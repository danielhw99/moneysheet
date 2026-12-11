package com.danielhw99.auth.google;
import com.danielhw99.common.persistence.BaseEntity;
import com.danielhw99.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
@Entity @Table(name="google_accounts")
public class GoogleAccount extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="user_id",nullable=false) private User user;
 @Column(nullable=false,length=255) private String subject;
 @Column(nullable=false,length=254) private String email;
 protected GoogleAccount() { }
 public GoogleAccount(User user,GoogleIdentity identity) { this.user=user;subject=identity.subject();email=identity.email(); }
 public User getUser() { return user; }
 public String getSubject() { return subject; }
 public String getEmail() { return email; }
}
