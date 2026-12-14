package dev.monkeypatch.rctiming.api.openapi;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Describes the REST API as OpenAPI 3 documents, generated from the controllers and DTOs so the contract cannot drift
 * from the code (#1050). Three documents are served under {@code /api/v1/openapi}:
 *
 * <ul>
 *   <li>{@code public}: the anonymous read endpoints a spectator board or an outside tool may call without signing in
 *       (events, results, championships, boards, about). Anyone on the venue network may fetch it, matching the
 *       endpoints it lists ({@code SecurityConfig}). {@code PublicOpenApiContractIT} pins it to the committed
 *       {@code docs/openapi/public.json}.</li>
 *   <li>{@code ext}: the outside-tool endpoints under {@code /api/ext/v1}, which need an API token. Anyone on the
 *       network may fetch the description (it holds no data); {@code ExtOpenApiContractIT} pins it to
 *       {@code docs/openapi/ext.json}.</li>
 *   <li>{@code official}: every other {@code /api/v1} endpoint, which needs an official's bearer token, and so does
 *       the document that lists them.</li>
 * </ul>
 *
 * <p>Springdoc builds each document on the first request that asks for it and keeps it; there is no database access
 * and no RaceHub connection.
 */
@Configuration
public class OpenApiConfig {

    /** Path prefixes of the anonymous endpoints, kept in step with the {@code permitAll} rules in SecurityConfig. */
    private static final String[] PUBLIC_PATHS = {
            "/api/v1/events/**", "/api/v1/events",
            "/api/v1/results/**",
            "/api/v1/championships/**",
            "/api/v1/public/**",
            "/api/v1/boards/**",
            "/api/v1/about", "/api/v1/about/ca.crt",
            "/api/v1/privacy-notice"
    };

    /** The version of the API's URL space ({@code /api/v1}); not the app's release number, so releases do not churn it. */
    private static final String API_VERSION = "v1";

    /** The OpenAPI 'info' block and the server address shared by both documents. */
    @Bean
    OpenAPI rcTimingOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("RCTimingControl API")
                        .version(API_VERSION)
                        .description("REST API of RCTimingControl, the race timing and race control program that runs "
                                + "at the venue. Only officials sign in; spectator and results endpoints are anonymous."))
                // Relative, so the document does not take the Host of whoever asked first (it is kept after the first
                // build) and is the same on every address the app answers on
                .servers(List.of(new Server().url("/")));
    }

    /**
     * Names each operation after its controller and method ({@code publicResultsGet}), not just the method name
     * ({@code get}, {@code get_1}), because a generated client names its methods from this id. A controller class and
     * method name is unique within the app, so the ids are stable and never need a numeric suffix.
     */
    @Bean
    GlobalOperationCustomizer operationIds() {
        return (operation, handlerMethod) -> {
            String controller = handlerMethod.getBeanType().getSimpleName().replaceFirst("Controller$", "");
            String method = handlerMethod.getMethod().getName();
            operation.setOperationId(Character.toLowerCase(controller.charAt(0)) + controller.substring(1)
                    + Character.toUpperCase(method.charAt(0)) + method.substring(1));
            return operation;
        };
    }

    /**
     * The anonymous read endpoints. These never ask for a sign-in, so the 401 and 403 answers that the shared error
     * advice would add to every operation are left out: a generated client should not wait for a challenge.
     */
    @Bean
    GroupedOpenApi publicApi() {
        return GroupedOpenApi.builder().group("public").pathsToMatch(PUBLIC_PATHS)
                .addOpenApiCustomizer(api -> api.getPaths().values().forEach(item -> item.readOperations().forEach(op -> {
                    op.getResponses().remove("401");
                    op.getResponses().remove("403");
                })))
                .build();
    }

    /**
     * The outside-tool API under {@code /api/ext/v1} (#750): every operation asks for an API token as a bearer.
     * The scope each needs is in the controller's Javadoc and in {@code docs/api.md}.
     */
    @Bean
    GroupedOpenApi extApi() {
        return GroupedOpenApi.builder().group("ext").pathsToMatch("/api/ext/v1/**")
                .addOpenApiCustomizer(api -> {
                    api.getComponents().addSecuritySchemes("apiToken",
                            new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("rct_ API token"));
                    api.addSecurityItem(new SecurityRequirement().addList("apiToken"));
                })
                .build();
    }

    /** All other {@code /api/v1} endpoints, for signed-in officials. */
    @Bean
    GroupedOpenApi officialApi() {
        return GroupedOpenApi.builder().group("official")
                .pathsToMatch("/api/v1/**").pathsToExclude(PUBLIC_PATHS)
                .addOpenApiCustomizer(api -> {
                    api.getComponents().addSecuritySchemes("bearerAuth",
                            new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"));
                    api.addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
                })
                .build();
    }
}
