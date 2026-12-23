package com.shop.common.config;

import com.shop.common.response.ErrorResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.OAuthFlow;
import io.swagger.v3.oas.annotations.security.OAuthFlows;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@OpenAPIDefinition(
    info = @Info(title = "Shop API", version = "1.0", description = "The shop is selected by the request host."),
    security = @SecurityRequirement(name = "keycloak"))
@SecurityScheme(name = "keycloak", type = SecuritySchemeType.OAUTH2,
    flows = @OAuthFlows(authorizationCode = @OAuthFlow(
        authorizationUrl = "${app.keycloak.base-url}/realms/${app.keycloak.realm}/protocol/openid-connect/auth",
        tokenUrl = "${app.keycloak.base-url}/realms/${app.keycloak.realm}/protocol/openid-connect/token")))
class OpenApiConfig {

  private static final Map<String, String> ERRORS = Map.of(
      "400", "Validation failed", "401", "Not authenticated", "403", "Not allowed", "404", "Not found",
      "409", "Conflict or concurrent modification", "422", "Business rule violated, e.g. INSUFFICIENT_STOCK",
      "429", "Rate limited", "500", "Unexpected error");

  /** Every endpoint documents the shared error shape. */
  @Bean
  OpenApiCustomizer errorResponses() {
    return api -> {
      ModelConverters.getInstance().readAll(ErrorResponse.class).forEach(api.getComponents()::addSchemas);
      var content = new Content().addMediaType("application/json",
          new MediaType().schema(new Schema<>().$ref("#/components/schemas/ErrorResponse")));
      api.getPaths().values().forEach(path -> path.readOperations().forEach(op -> ERRORS.forEach(
          (status, text) -> op.getResponses().addApiResponse(status, new ApiResponse().description(text).content(content)))));
    };
  }
}
