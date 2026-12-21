package com.danielhw99.auth.reset;
public interface PasswordResetMailSender {
 void verification(String email,String code);
}
