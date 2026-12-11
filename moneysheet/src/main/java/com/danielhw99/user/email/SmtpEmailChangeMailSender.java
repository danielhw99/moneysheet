package com.danielhw99.user.email;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
@Component
public class SmtpEmailChangeMailSender implements EmailChangeMailSender {
 private final ObjectProvider<JavaMailSender> sender;
 private final String from;
 public SmtpEmailChangeMailSender(ObjectProvider<JavaMailSender> sender,@Value("${moneysheet.mail.from:moneysheet.site@gmail.com}") String from){this.sender=sender;this.from=from;}
 @Override public void verification(String email,String code){send(email,"[MoneySheet] 이메일 변경 인증번호","이메일 변경 인증번호: "+code+"\n10분 이내에 입력해 주세요.\n본인이 요청하지 않았다면 입력하거나 공유하지 마세요.");}
 @Override public void changed(String email){send(email,"[MoneySheet] 계정 이메일 변경 안내","MoneySheet 계정의 이메일 주소가 변경되어 모든 기기에서 로그아웃했습니다.\n본인이 변경하지 않았다면 즉시 "+from+"으로 문의해 주세요.\n개인정보 보호를 위해 변경된 주소는 이 메일에 표시하지 않습니다.");}
 private void send(String email,String subject,String text){
  var client=sender.getIfAvailable();if(client==null)throw new IllegalStateException("SMTP is not configured");
  var message=new SimpleMailMessage();message.setFrom(from);message.setTo(email);message.setSubject(subject);message.setText(text);client.send(message);
 }
}
