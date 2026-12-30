package io.removebackground.api.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.util.Base64;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${app.email-verification.enabled:true}")
    private boolean verificationEnabled;

    @Value("${app.email-verification.base-url:http://localhost:5173}")
    private String baseUrl;

    @Value("${spring.mail.username:}")
    private String fromAddress;

    // ── Inline SVG logo — static version of the favicon (Before/After split, no animation) ──
    private static final String LOGO_DATA_URL;
    static {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 64 64\">"
                + "<defs><clipPath id=\"s\"><rect width=\"64\" height=\"64\" rx=\"14\"/></clipPath></defs>"
                // Full indigo background
                + "<rect width=\"64\" height=\"64\" rx=\"14\" fill=\"#4f46e5\"/>"
                // Right-half checkered overlay (transparency concept)
                + "<g clip-path=\"url(#s)\">"
                + "<rect x=\"32\" y=\"0\"  width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"40\" y=\"0\"  width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"48\" y=\"0\"  width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"56\" y=\"0\"  width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"32\" y=\"8\"  width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"40\" y=\"8\"  width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"48\" y=\"8\"  width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"56\" y=\"8\"  width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"32\" y=\"16\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"40\" y=\"16\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"48\" y=\"16\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"56\" y=\"16\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"32\" y=\"24\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"40\" y=\"24\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"48\" y=\"24\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"56\" y=\"24\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"32\" y=\"32\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"40\" y=\"32\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"48\" y=\"32\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"56\" y=\"32\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"32\" y=\"40\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"40\" y=\"40\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"48\" y=\"40\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"56\" y=\"40\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"32\" y=\"48\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"40\" y=\"48\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"48\" y=\"48\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"56\" y=\"48\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"32\" y=\"56\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"40\" y=\"56\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "<rect x=\"48\" y=\"56\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.08\"/>"
                + "<rect x=\"56\" y=\"56\" width=\"8\" height=\"8\" fill=\"#fff\" opacity=\"0.25\"/>"
                + "</g>"
                // Photo frame
                + "<rect x=\"12\" y=\"16\" width=\"40\" height=\"32\" rx=\"4\" fill=\"none\" stroke=\"white\" stroke-width=\"2.5\"/>"
                // Sun
                + "<circle cx=\"23\" cy=\"27\" r=\"4\" fill=\"white\"/>"
                // Mountain landscape
                + "<path d=\"M12 40 l10-10 a3 3 0 014 0 l8 8 m0 0 l4-4 a3 3 0 014 0 l6 6\""
                + " stroke=\"white\" stroke-width=\"2.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>"
                // Static center divider line
                + "<line x1=\"32\" y1=\"14\" x2=\"32\" y2=\"50\" stroke=\"white\" stroke-width=\"1.5\" stroke-dasharray=\"4,3\" opacity=\"0.6\"/>"
                + "</svg>";
        LOGO_DATA_URL = "data:image/svg+xml;base64,"
                + Base64.getEncoder().encodeToString(svg.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public boolean isEnabled() {
        return verificationEnabled && fromAddress != null && !fromAddress.isBlank();
    }

    private static final Set<String> LANGUAGES = Set.of("de", "en", "fr", "es", "tr");

    /** The website exists in these languages only; anything else gets English. */
    private static String supported(String lang) {
        return lang != null && LANGUAGES.contains(lang) ? lang : "en";
    }

    // ── Verification / Welcome email ─────────────────────────────────────────

    /**
     * @param welcome true = first registration (shows welcome section), false = resend only
     * @return whether the mail server took it; a failure is logged, never thrown
     */
    public boolean sendVerificationEmail(String toEmail, String token, String lang, boolean welcome) {
        if (!isEnabled()) {
            log.info("Email verification disabled — skipping for {}", toEmail);
            return false;
        }
        try {
            var message = mailSender.createMimeMessage();
            var helper  = new MimeMessageHelper(message, "UTF-8");
            helper.setTo(toEmail);
            helper.setFrom(fromAddress);

            lang = supported(lang);
            String verifyLink = baseUrl + "/" + lang + "/verify/" + token;

            record EmailContent(
                    String subject,
                    String welcomeHeadline,
                    String welcomeSubline,
                    String greeting,
                    String body,
                    String btnText,
                    String validity,
                    String footer
            ) {}

            EmailContent c = switch (lang) {
                case "de" -> new EmailContent(
                    "E-Mail-Adresse bestätigen – remove-bg.to",
                    "Willkommen bei remove-bg.to!",
                    "Dein Konto ist fast fertig. Bestätige jetzt deine E-Mail-Adresse.",
                    "Hallo,",
                    "bitte klicke auf den folgenden Link, um deine E-Mail-Adresse zu bestätigen.",
                    "E-Mail bestätigen",
                    "Dieser Link ist 1 Stunde gültig.",
                    "remove-bg.to · Automatische Nachricht, bitte nicht antworten."
                );
                case "fr" -> new EmailContent(
                    "Vérifiez votre adresse e-mail – remove-bg.to",
                    "Bienvenue sur remove-bg.to !",
                    "Votre compte est presque prêt. Vérifiez votre adresse e-mail maintenant.",
                    "Bonjour,",
                    "veuillez cliquer sur le lien ci-dessous pour vérifier votre adresse e-mail.",
                    "Vérifier l'e-mail",
                    "Ce lien est valide 1 heure.",
                    "remove-bg.to · Message automatique, merci de ne pas répondre."
                );
                case "es" -> new EmailContent(
                    "Verifica tu correo electrónico – remove-bg.to",
                    "¡Bienvenido a remove-bg.to!",
                    "Tu cuenta está casi lista. Confirma tu dirección de correo ahora.",
                    "Hola,",
                    "por favor haz clic en el siguiente enlace para verificar tu dirección de correo.",
                    "Verificar correo",
                    "Este enlace es válido durante 1 hora.",
                    "remove-bg.to · Mensaje automático, por favor no respondas."
                );
                case "tr" -> new EmailContent(
                    "E-posta adresinizi doğrulayın – remove-bg.to",
                    "remove-bg.to'ya hoş geldiniz!",
                    "Hesabınız neredeyse hazır. E-posta adresinizi şimdi doğrulayın.",
                    "Merhaba,",
                    "e-posta adresinizi doğrulamak için lütfen aşağıdaki bağlantıya tıklayın.",
                    "E-postayı doğrula",
                    "Bu bağlantı 1 saat geçerlidir.",
                    "remove-bg.to · Otomatik mesaj, lütfen yanıtlamayın."
                );
                default -> new EmailContent(
                    "Verify your email address – remove-bg.to",
                    "Welcome to remove-bg.to!",
                    "Your account is almost ready. Please confirm your email address.",
                    "Hello,",
                    "please click the link below to verify your email address.",
                    "Verify email",
                    "This link is valid for 1 hour.",
                    "remove-bg.to · Automated message, please do not reply."
                );
            };

            helper.setSubject(c.subject());

            String welcomeSection = welcome ? """
                <tr>
                  <td style="padding:0 0 28px">
                    <p style="margin:0 0 6px;font-size:22px;font-weight:700;color:#111827;line-height:1.3">%s</p>
                    <p style="margin:0;font-size:15px;color:#6b7280;line-height:1.5">%s</p>
                  </td>
                </tr>
                """.formatted(c.welcomeHeadline(), c.welcomeSubline()) : "";

            String html = """
                <div style="background:#f3f4f6;padding:32px 16px;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Helvetica,Arial,sans-serif">
                  <table width="100%%" cellpadding="0" cellspacing="0" style="max-width:520px;margin:0 auto">
                    <!-- Header -->
                    <tr>
                      <td style="background:#4f46e5;border-radius:16px 16px 0 0;padding:28px 40px;text-align:center">
                        <img src="%s" width="48" height="48" alt="" style="display:inline-block;vertical-align:middle;margin-right:10px;border-radius:10px">
                        <span style="color:#fff;font-size:20px;font-weight:700;vertical-align:middle;letter-spacing:-0.3px">remove-bg.to</span>
                      </td>
                    </tr>
                    <!-- Body -->
                    <tr>
                      <td style="background:#fff;padding:40px;border-radius:0 0 16px 16px">
                        <table width="100%%" cellpadding="0" cellspacing="0">
                          %s
                          <tr>
                            <td style="padding:0 0 6px">
                              <p style="margin:0;font-size:16px;color:#111827;font-weight:500">%s</p>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:0 0 32px">
                              <p style="margin:0;font-size:15px;color:#374151;line-height:1.6">%s</p>
                            </td>
                          </tr>
                          <tr>
                            <td style="text-align:center;padding:0 0 32px">
                              <a href="%s" style="display:inline-block;padding:14px 36px;background:#4f46e5;color:#fff;border-radius:10px;text-decoration:none;font-weight:700;font-size:15px">%s →</a>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:0 0 32px;text-align:center">
                              <p style="margin:0;font-size:13px;color:#9ca3af">%s</p>
                            </td>
                          </tr>
                          <tr>
                            <td style="border-top:1px solid #f3f4f6;padding:24px 0 0;text-align:center">
                              <p style="margin:0;font-size:11px;color:#d1d5db">%s</p>
                            </td>
                          </tr>
                        </table>
                      </td>
                    </tr>
                  </table>
                </div>
                """.formatted(
                    LOGO_DATA_URL,
                    welcomeSection,
                    c.greeting(), c.body(),
                    verifyLink, c.btnText(),
                    c.validity(),
                    c.footer()
            );

            helper.setText(html, true);
            mailSender.send(message);
            log.info("Verification email sent to {} [lang={}, welcome={}]", toEmail, lang, welcome);
            return true;
        } catch (Exception e) {
            log.error("Failed to send verification email to {}: {}", toEmail, e.getMessage());
            return false;
        }
    }

    // ── Password reset email ─────────────────────────────────────────────────

    public boolean sendPasswordResetEmail(String toEmail, String token, String lang) {
        if (!isEnabled()) {
            log.info("Email disabled — skipping password reset for {}", toEmail);
            return false;
        }
        try {
            var message = mailSender.createMimeMessage();
            var helper  = new MimeMessageHelper(message, "UTF-8");
            helper.setTo(toEmail);
            helper.setFrom(fromAddress);

            lang = supported(lang);
            String resetLink = baseUrl + "/" + lang + "/reset-password/" + token;

            record EmailContent(String subject, String greeting, String body, String btnText, String validity, String footer) {}

            EmailContent c = switch (lang) {
                case "de" -> new EmailContent(
                    "Passwort zurücksetzen – remove-bg.to",
                    "Hallo,",
                    "klicke auf den folgenden Link, um dein Passwort zurückzusetzen.",
                    "Passwort zurücksetzen",
                    "Dieser Link ist 1 Stunde gültig. Falls du kein Passwort-Reset angefordert hast, ignoriere diese E-Mail.",
                    "remove-bg.to · Automatische Nachricht, bitte nicht antworten."
                );
                case "fr" -> new EmailContent(
                    "Réinitialiser le mot de passe – remove-bg.to",
                    "Bonjour,",
                    "cliquez sur le lien ci-dessous pour réinitialiser votre mot de passe.",
                    "Réinitialiser le mot de passe",
                    "Ce lien est valide 1 heure. Si vous n'avez pas demandé de réinitialisation, ignorez cet e-mail.",
                    "remove-bg.to · Message automatique, merci de ne pas répondre."
                );
                case "es" -> new EmailContent(
                    "Restablecer contraseña – remove-bg.to",
                    "Hola,",
                    "haz clic en el siguiente enlace para restablecer tu contraseña.",
                    "Restablecer contraseña",
                    "Este enlace es válido durante 1 hora. Si no solicitaste un restablecimiento, ignora este correo.",
                    "remove-bg.to · Mensaje automático, por favor no respondas."
                );
                case "tr" -> new EmailContent(
                    "Şifre sıfırlama – remove-bg.to",
                    "Merhaba,",
                    "şifrenizi sıfırlamak için aşağıdaki bağlantıya tıklayın.",
                    "Şifreyi sıfırla",
                    "Bu bağlantı 1 saat geçerlidir. Şifre sıfırlama isteğinde bulunmadıysanız bu e-postayı görmezden gelin.",
                    "remove-bg.to · Otomatik mesaj, lütfen yanıtlamayın."
                );
                default -> new EmailContent(
                    "Reset your password – remove-bg.to",
                    "Hello,",
                    "click the link below to reset your password.",
                    "Reset password",
                    "This link is valid for 1 hour. If you did not request a password reset, please ignore this email.",
                    "remove-bg.to · Automated message, please do not reply."
                );
            };

            helper.setSubject(c.subject());
            String html = """
                <div style="background:#f3f4f6;padding:32px 16px;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Helvetica,Arial,sans-serif">
                  <table width="100%%" cellpadding="0" cellspacing="0" style="max-width:520px;margin:0 auto">
                    <!-- Header -->
                    <tr>
                      <td style="background:#4f46e5;border-radius:16px 16px 0 0;padding:28px 40px;text-align:center">
                        <img src="%s" width="48" height="48" alt="" style="display:inline-block;vertical-align:middle;margin-right:10px;border-radius:10px">
                        <span style="color:#fff;font-size:20px;font-weight:700;vertical-align:middle;letter-spacing:-0.3px">remove-bg.to</span>
                      </td>
                    </tr>
                    <!-- Body -->
                    <tr>
                      <td style="background:#fff;padding:40px;border-radius:0 0 16px 16px">
                        <table width="100%%" cellpadding="0" cellspacing="0">
                          <tr>
                            <td style="padding:0 0 6px">
                              <p style="margin:0;font-size:16px;color:#111827;font-weight:500">%s</p>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:0 0 32px">
                              <p style="margin:0;font-size:15px;color:#374151;line-height:1.6">%s</p>
                            </td>
                          </tr>
                          <tr>
                            <td style="text-align:center;padding:0 0 32px">
                              <a href="%s" style="display:inline-block;padding:14px 36px;background:#4f46e5;color:#fff;border-radius:10px;text-decoration:none;font-weight:700;font-size:15px">%s →</a>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:0 0 32px;text-align:center">
                              <p style="margin:0;font-size:13px;color:#9ca3af">%s</p>
                            </td>
                          </tr>
                          <tr>
                            <td style="border-top:1px solid #f3f4f6;padding:24px 0 0;text-align:center">
                              <p style="margin:0;font-size:11px;color:#d1d5db">%s</p>
                            </td>
                          </tr>
                        </table>
                      </td>
                    </tr>
                  </table>
                </div>
                """.formatted(
                    LOGO_DATA_URL,
                    c.greeting(), c.body(),
                    resetLink, c.btnText(),
                    c.validity(),
                    c.footer()
            );

            helper.setText(html, true);
            mailSender.send(message);
            log.info("Password reset email sent to {} [lang={}]", toEmail, lang);
            return true;
        } catch (Exception e) {
            log.error("Failed to send password reset email to {}: {}", toEmail, e.getMessage());
            return false;
        }
    }
}
