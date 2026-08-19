package app.scrimmate.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * The default mailer: prints the message to the log instead of sending it.
 *
 * <p>Active whenever {@code spring.mail.host} is unset, which is the state a
 * fresh clone starts in. The verification link is printed in a deliberately
 * loud block so it can't be missed while scrolling Spring's startup output.
 */
@Component
@ConditionalOnProperty(name = "spring.mail.host", matchIfMissing = true, havingValue = "")
public class LoggingMailer implements Mailer {

    private static final Logger log = LoggerFactory.getLogger(LoggingMailer.class);

    @Override
    public void send(String to, String subject, String body) {
        log.info("""

                ╔══════════════════════════════════════════════════════════════════
                ║ EMAIL (not sent — no SMTP configured)
                ║ To:      {}
                ║ Subject: {}
                ╠══════════════════════════════════════════════════════════════════
                {}
                ╚══════════════════════════════════════════════════════════════════
                """, to, subject, body);
    }

    @Override
    public boolean isDevMode() {
        return true;
    }
}
