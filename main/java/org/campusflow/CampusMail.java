package org.campusflow;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
class CampusMail {
    private final JavaMailSender mail;
    private final String sender;

    CampusMail(JavaMailSender mail,@Value("${spring.mail.username}") String sender) {
        this.mail=mail;
        this.sender=sender;
    }

    void requireConfigured() {
        if (sender.isBlank()) throw new Problem(HttpStatus.SERVICE_UNAVAILABLE,"邮件服务还未配置");
    }

    void send(String recipient,String subject,String body) {
        requireConfigured();
        var message=new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(body);
        mail.send(message);
    }
}
