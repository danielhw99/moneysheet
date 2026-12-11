package com.danielhw99.user.email;
public interface EmailChangeMailSender {
 void verification(String email,String code);
 void changed(String email);
}
