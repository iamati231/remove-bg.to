package io.removebackground.api.config;

import io.removebackground.api.security.JwtAuthFilter;
import jakarta.servlet.DispatcherType;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;

    @Value("${app.security.allowed-origins:http://localhost:3000,http://localhost:5173}")
    private String allowedOrigins;

    @Value("${app.security.swagger-enabled:false}")
    private boolean swaggerEnabled;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            // Caddy is the single source of truth for X-Frame-Options and X-Content-Type-Options
            // (see Caddyfile) — disable Spring Security's own copies so responses don't carry
            // two conflicting values for the same header.
            .headers(headers -> headers
                .frameOptions(frame -> frame.disable())
                .contentTypeOptions(contentTypeOptions -> contentTypeOptions.disable())
            )
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> {
                auth
                    // A failed request is forwarded to the error page; a guest must get its status, not 403.
                    // Only that forward is open, not the /error path itself.
                    .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                    .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                    .requestMatchers("/api/v1/auth/**").permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/v1/jobs").permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/v1/jobs/from-url").permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/jobs/*").permitAll()
                    // Guest jobs have no owner: whoever knows the random ID may delete them, as with reading.
                    // Jobs of an account are protected by the ownership check in the controller.
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/jobs/*").permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/jobs/*/files/*").permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/jobs/*/files/*/input").permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/jobs/*/archive").permitAll()
                    .requestMatchers("/api/v1/stripe/**").permitAll()
                    .requestMatchers("/api/v1/user/checkout").permitAll()
                    .requestMatchers("/api/v2/**").permitAll()
                    .requestMatchers("/actuator/health").permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/status").permitAll()
                    // Prometheus scrape endpoint — restrict to localhost/internal network in prod
                    // via reverse proxy (Caddy/Nginx), not exposed publicly
                    .requestMatchers("/actuator/prometheus").hasRole("ADMIN");

                if (swaggerEnabled) {
                    auth.requestMatchers(
                        "/swagger-ui/**",
                        "/swagger-ui.html",
                        "/v3/api-docs/**"
                    ).permitAll();
                }

                auth.anyRequest().authenticated();
            })
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());

        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Requested-With"));
        config.setAllowCredentials(true);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
