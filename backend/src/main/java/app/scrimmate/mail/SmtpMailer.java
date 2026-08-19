package app.scrimmate.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Real delivery. Wakes up only when {@code spring.mail.host} is configured;
 * otherwise {@link LoggingMailer} handles everything.
 *
 * <p>A send failure is logged rather than thrown. Registration has already
 * succeeded by the time this runs, and failing the whole request because a
 * mail server hiccupped would leave the user with no account and no
 * explanation. They can request a new link instead.
 */
@Component
@ConditionalOnProperty(name = "spring.mail.host")
public class SmtpMailer implements Mailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpMailer.class);

    private final JavaMailSender sender;
    private final String from;

    public SmtpMailer(JavaMailSender sender,
                      @org.springframework.beans.factory.annotation.Value(
                              "${app.mail.from:no-reply@scrimmate.app}") String from) {
        this.sender = sender;
        this.from = from;
    }

    @Override
    public void send(String to, String subject, String body) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            sender.send(message);
            log.info("Sent '{}' to {}", subject, to);
        } catch (Exception e) {
            log.error("Could not send '{}' to {}: {}", subject, to, e.getMessage());
        }
    }

    @Override
    public boolean isDevMode() {
        return false;
    }
}
