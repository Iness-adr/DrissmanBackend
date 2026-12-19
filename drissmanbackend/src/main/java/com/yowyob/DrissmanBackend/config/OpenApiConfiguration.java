package com.yowyob.DrissmanBackend.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Documentation générée. Le contrat de référence reste docs/api/drissman-openapi.yaml. */
@Configuration
public class OpenApiConfiguration {

    @Bean
    OpenAPI openApi(@Value("${drissman.openapi.server-url}") String serverUrl) {
        OpenAPI api = new OpenAPI()
                .info(new Info().title("API DRISSMAN").version("v1"))
                .components(new Components().addSecuritySchemes("kernelJwt",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("kernelJwt"));
        return serverUrl.isBlank() ? api : api.addServersItem(new Server().url(serverUrl));
    }
}
