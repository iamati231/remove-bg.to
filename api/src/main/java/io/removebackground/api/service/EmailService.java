package io.removebackground.api.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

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

    public boolean isEnabled() {
        return verificationEnabled && fromAddress != null && !fromAddress.isBlank();
    }

    public void sendVerificationEmail(String toEmail, String token, String lang) {
        if (!isEnabled()) {
            log.info("Email verification disabled — skipping for {}", toEmail);
            return;
        }
        try {
            var message = mailSender.createMimeMessage();
            var helper = new MimeMessageHelper(message, "UTF-8");
            helper.setTo(toEmail);
            helper.setFrom(fromAddress);

            String verifyLink = baseUrl + "/" + lang + "/verify/" + token;

            record EmailContent(String subject, String greeting, String body, String btnText, String validity) {}

            EmailContent content = switch (lang != null ? lang : "en") {
                case "de" -> new EmailContent(
                    "E-Mail-Adresse bestätigen – remove-bg.to",
                    "Hallo,",
                    "bitte klicke auf den folgenden Link, um deine E-Mail-Adresse zu bestätigen.",
                    "E-Mail bestätigen",
                    "Dieser Link ist 1 Stunde gültig."
                );
                case "fr" -> new EmailContent(
                    "Vérifiez votre adresse e-mail – remove-bg.to",
                    "Bonjour,",
                    "veuillez cliquer sur le lien ci-dessous pour vérifier votre adresse e-mail.",
                    "Vérifier l'e-mail",
                    "Ce lien est valide 1 heure."
                );
                case "es" -> new EmailContent(
                    "Verifica tu correo electrónico – remove-bg.to",
                    "Hola,",
                    "por favor haz clic en el siguiente enlace para verificar tu dirección de correo.",
                    "Verificar correo",
                    "Este enlace es válido durante 1 hora."
                );
                case "tr" -> new EmailContent(
                    "E-posta adresinizi doğrulayın – remove-bg.to",
                    "Merhaba,",
                    "e-posta adresinizi doğrulamak için lütfen aşağıdaki bağlantıya tıklayın.",
                    "E-postayı doğrula",
                    "Bu bağlantı 1 saat geçerlidir."
                );
                default -> new EmailContent(
                    "Verify your email address – remove-bg.to",
                    "Hello,",
                    "please click the link below to verify your email address.",
                    "Verify email",
                    "This link is valid for 1 hour."
                );
            };

            helper.setSubject(content.subject());
            String html = """
                <div style="font-family:sans-serif;max-width:480px;margin:0 auto;padding:32px;background:#fff">
                  <div style="margin-bottom:24px">
                    <span style="background:#4f46e5;color:#fff;padding:6px 14px;border-radius:8px;font-size:14px;font-weight:bold">remove-bg.to</span>
                  </div>
                  <p style="color:#374151;font-size:16px;margin-bottom:8px">%s</p>
                  <p style="color:#374151;font-size:16px;margin-bottom:24px">%s</p>
                  <a href="%s"
                     style="display:inline-block;padding:12px 28px;background:#4f46e5;color:#fff;border-radius:8px;text-decoration:none;font-weight:bold;font-size:15px">
                    %s →
                  </a>
                  <p style="color:#9ca3af;font-size:12px;margin-top:24px">%s</p>
                  <hr style="border:none;border-top:1px solid #f3f4f6;margin:24px 0">
                  <p style="color:#d1d5db;font-size:11px">remove-bg.to · Automated message, please do not reply.</p>
                </div>
                """.formatted(content.greeting(), content.body(), verifyLink, content.btnText(), content.validity());

            helper.setText(html, true);
            mailSender.send(message);
            log.info("Verification email sent to {} [lang={}]", toEmail, lang);
        } catch (Exception e) {
            log.error("Failed to send verification email to {}: {}", toEmail, e.getMessage());
        }
    }

    public void sendPasswordResetEmail(String toEmail, String token, String lang) {
        if (!isEnabled()) {
            log.info("Email disabled — skipping password reset for {}", toEmail);
            return;
        }
        try {
            var message = mailSender.createMimeMessage();
            var helper = new MimeMessageHelper(message, "UTF-8");
            helper.setTo(toEmail);
            helper.setFrom(fromAddress);

            String resetLink = baseUrl + "/" + lang + "/reset-password/" + token;

            record EmailContent(String subject, String greeting, String body, String btnText, String validity) {}

            EmailContent content = switch (lang != null ? lang : "en") {
                case "de" -> new EmailContent(
                    "Passwort zurücksetzen – remove-bg.to",
                    "Hallo,",
                    "klicke auf den folgenden Link, um dein Passwort zurückzusetzen.",
                    "Passwort zurücksetzen",
                    "Dieser Link ist 1 Stunde gültig. Falls du kein Passwort-Reset angefordert hast, ignoriere diese E-Mail."
                );
                case "fr" -> new EmailContent(
                    "Réinitialiser le mot de passe – remove-bg.to",
                    "Bonjour,",
                    "cliquez sur le lien ci-dessous pour réinitialiser votre mot de passe.",
                    "Réinitialiser le mot de passe",
                    "Ce lien est valide 1 heure. Si vous n'avez pas demandé de réinitialisation, ignorez cet e-mail."
                );
                case "es" -> new EmailContent(
                    "Restablecer contraseña – remove-bg.to",
                    "Hola,",
                    "haz clic en el siguiente enlace para restablecer tu contraseña.",
                    "Restablecer contraseña",
                    "Este enlace es válido durante 1 hora. Si no solicitaste un restablecimiento, ignora este correo."
                );
                case "tr" -> new EmailContent(
                    "Şifre sıfırlama – remove-bg.to",
                    "Merhaba,",
                    "şifrenizi sıfırlamak için aşağıdaki bağlantıya tıklayın.",
                    "Şifreyi sıfırla",
                    "Bu bağlantı 1 saat geçerlidir. Şifre sıfırlama isteğinde bulunmadıysanız bu e-postayı görmezden gelin."
                );
                default -> new EmailContent(
                    "Reset your password – remove-bg.to",
                    "Hello,",
                    "click the link below to reset your password.",
                    "Reset password",
                    "This link is valid for 1 hour. If you did not request a password reset, please ignore this email."
                );
            };

            helper.setSubject(content.subject());
            String html = """
                <div style="font-family:sans-serif;max-width:480px;margin:0 auto;padding:32px;background:#fff">
                  <div style="margin-bottom:24px">
                    <span style="background:#4f46e5;color:#fff;padding:6px 14px;border-radius:8px;font-size:14px;font-weight:bold">remove-bg.to</span>
                  </div>
                  <p style="color:#374151;font-size:16px;margin-bottom:8px">%s</p>
                  <p style="color:#374151;font-size:16px;margin-bottom:24px">%s</p>
                  <a href="%s"
                     style="display:inline-block;padding:12px 28px;background:#4f46e5;color:#fff;border-radius:8px;text-decoration:none;font-weight:bold;font-size:15px">
                    %s →
                  </a>
                  <p style="color:#9ca3af;font-size:12px;margin-top:24px">%s</p>
                  <hr style="border:none;border-top:1px solid #f3f4f6;margin:24px 0">
                  <p style="color:#d1d5db;font-size:11px">remove-bg.to · Automated message, please do not reply.</p>
                </div>
                """.formatted(content.greeting(), content.body(), resetLink, content.btnText(), content.validity());

            helper.setText(html, true);
            mailSender.send(message);
            log.info("Password reset email sent to {} [lang={}]", toEmail, lang);
        } catch (Exception e) {
            log.error("Failed to send password reset email to {}: {}", toEmail, e.getMessage());
        }
    }
}
