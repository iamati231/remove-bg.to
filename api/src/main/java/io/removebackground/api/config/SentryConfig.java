package io.removebackground.api.config;

import io.sentry.Sentry;
import io.sentry.SentryBaseEvent;
import io.sentry.SentryOptions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Set;

/**
 * Strips credentials and account names from events and transactions before they leave for Sentry.
 *
 * <p>{@code sendDefaultPii} is intentionally enabled (IP + request context for debugging),
 * but that also attaches the raw request headers and cookies — including the HttpOnly auth
 * cookie and any Authorization bearer token. Those must never leave this server.
 */
@Configuration
public class SentryConfig {

    private static final Set<String> SENSITIVE_HEADERS = Set.of("cookie", "authorization");

    @Bean
    public Sentry.OptionsConfiguration<SentryOptions> sentryOptionsConfiguration() {
        return options -> {
            options.setBeforeSend((event, hint) -> scrub(event));
            options.setBeforeSendTransaction((transaction, hint) -> scrub(transaction));
        };
    }

    private static <T extends SentryBaseEvent> T scrub(T event) {
        // the username is the account's e-mail address; the IP address stays
        var user = event.getUser();
        if (user != null) {
            user.setUsername(null);
        }
        var request = event.getRequest();
        if (request != null) {
            request.setCookies(null);
            if (request.getHeaders() != null) {
                var filtered = new LinkedHashMap<>(request.getHeaders());
                filtered.keySet().removeIf(h -> SENSITIVE_HEADERS.contains(h.toLowerCase(Locale.ROOT)));
                request.setHeaders(filtered);
            }
        }
        return event;
    }
}
