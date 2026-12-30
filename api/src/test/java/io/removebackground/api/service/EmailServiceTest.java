package io.removebackground.api.service;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Account mails link to one of the languages the website has. */
class EmailServiceTest {

    private static final String BASE = "https://app.example.test";

    @Test
    void linksUseTheRequestedLanguage() throws Exception {
        for (String lang : new String[]{"de", "en", "fr", "es", "tr"}) {
            assertThat(resetMail(lang)).contains(BASE + "/" + lang + "/reset-password/TOKEN");
            assertThat(verifyMail(lang)).contains(BASE + "/" + lang + "/verify/TOKEN");
        }
    }

    @Test
    void otherValuesFallBackToEnglish() throws Exception {
        for (String lang : new String[]{"xx", "de-DE", "", null}) {
            assertThat(resetMail(lang)).contains(BASE + "/en/reset-password/TOKEN");
            assertThat(verifyMail(lang)).contains(BASE + "/en/verify/TOKEN");
        }
    }

    private static String resetMail(String lang) throws Exception {
        JavaMailSender sender = sender();
        service(sender).sendPasswordResetEmail("user@example.test", "TOKEN", lang);
        return sentHtml(sender);
    }

    private static String verifyMail(String lang) throws Exception {
        JavaMailSender sender = sender();
        service(sender).sendVerificationEmail("user@example.test", "TOKEN", lang, true);
        return sentHtml(sender);
    }

    private static JavaMailSender sender() {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        return sender;
    }

    private static EmailService service(JavaMailSender sender) {
        EmailService mail = new EmailService(sender);
        ReflectionTestUtils.setField(mail, "verificationEnabled", true);
        ReflectionTestUtils.setField(mail, "fromAddress", "from@example.test");
        ReflectionTestUtils.setField(mail, "baseUrl", BASE);
        return mail;
    }

    private static String sentHtml(JavaMailSender sender) throws Exception {
        var sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(sent.capture());
        return (String) sent.getValue().getContent();
    }
}
