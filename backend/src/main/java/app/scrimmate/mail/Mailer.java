package app.scrimmate.mail;

/**
 * Sending an email, abstracted so the app has no hard dependency on an SMTP
 * server existing.
 *
 * <p>That matters more than it sounds. If verification could only work with
 * real SMTP credentials, then cloning this repo and running it would produce
 * an app where nobody can sign up — which is the single fastest way to make a
 * portfolio project look broken. {@link LoggingMailer} prints the link to the
 * console instead, so the flow is fully exercisable with zero configuration,
 * and {@link SmtpMailer} takes over the moment {@code spring.mail.host} is set.
 */
public interface Mailer {

    void send(String to, String subject, String body);

    /**
     * True when mail is only being logged, not delivered. The API surfaces this
     * so the UI can show the verification link directly in dev rather than
     * telling someone to check an inbox that will never receive anything.
     */
    boolean isDevMode();
}
