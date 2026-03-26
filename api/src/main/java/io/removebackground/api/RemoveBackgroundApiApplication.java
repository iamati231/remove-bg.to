package io.removebackground.api;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableAsync
@EnableScheduling
@OpenAPIDefinition(info = @Info(
        title = "remove-bg.to API",
        version = "2.0",
        description = "Background removal API. Requires a STARTER or PRO API key in the Authorization header."
))
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "API Key",
        in = SecuritySchemeIn.HEADER
)
public class RemoveBackgroundApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(RemoveBackgroundApiApplication.class, args);
    }
}
