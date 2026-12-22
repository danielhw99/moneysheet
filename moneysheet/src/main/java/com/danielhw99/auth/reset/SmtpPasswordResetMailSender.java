package com.danielhw99.auth.reset;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class SmtpPasswordResetMailSender implements PasswordResetMailSender {
 private final ObjectProvider<JavaMailSender> sender;
 private final String from;
 public SmtpPasswordResetMailSender(ObjectProvider<JavaMailSender> sender,@Value("${moneysheet.mail.from:moneysheet.site@gmail.com}") String from){this.sender=sender;this.from=from;}
 @Override public void verification(String email,String code){send(email,"[MoneySheet] 비밀번호 재설정 인증번호","비밀번호 재설정 인증번호: "+code+"\n10분 이내에 입력해 주세요. 본인이 요청하지 않았다면 입력하거나 공유하지 마세요.");}
 private void send(String email,String subject,String text){
  var client=sender.getIfAvailable();if(client==null)throw new IllegalStateException("SMTP is not configured");
  var message=new SimpleMailMessage();message.setFrom(from);message.setTo(email);message.setSubject(subject);message.setText(text);client.send(message);
 }
}
