package com.example.eventticketplatform.user.service;

import com.example.eventticketplatform.user.config.RabbitConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class EmailVerificationListener {
    private static final Logger log = LoggerFactory.getLogger(EmailVerificationListener.class);

    private final JavaMailSender mailSender;
    private final String baseUrl;
    private final String mailFrom;

    public EmailVerificationListener(
            @Autowired(required = false) JavaMailSender mailSender,
            @Value("${app.auth.verify-base-url:http://localhost:8080/api/v1/auth/verify-email}") String baseUrl,
            @Value("${spring.mail.username:noreply@eventticket.local}") String mailFrom) {
        this.mailSender = mailSender;
        this.baseUrl = baseUrl;
        this.mailFrom = mailFrom;
    }

    @RabbitListener(queues = RabbitConfig.VERIFICATION_QUEUE)
    public void handleUserRegistered(Map<String, String> payload) {
        String email = payload.get("email");
        String token = payload.get("token");
        String verifyLink = baseUrl + "?token=" + token;

        if (mailSender == null) {
            log.info("SMTP not configured; verification link for {}: {}", email, verifyLink);
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(mailFrom);
            msg.setTo(email);
            msg.setSubject("Verify your Event Ticket Platform account");
            msg.setText("Click this link to verify your email: " + verifyLink);
            mailSender.send(msg);
            log.info("Verification email sent to {}", email);
        } catch (Exception e) {
            log.warn("Failed to send email to {} (link: {}): {}", email, verifyLink, e.getMessage());
        }
    }
}
