package com.shop.common.security;

import com.shop.common.exception.ErrorCode;
import com.shop.common.ratelimit.RateLimitFilter;
import com.shop.common.ratelimit.RateLimitProperties;
import com.shop.common.ratelimit.RateLimiter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
@EnableConfigurationProperties(RateLimitProperties.class)
public class SecurityConfig {

  private static final String SHOP_ADMIN = "SHOP_ADMIN";
  private static final String SHOP_STAFF = "SHOP_STAFF";

  @Bean
  SecurityFilterChain api(HttpSecurity http, ErrorWriter errors, RateLimiter limiter,
      RateLimitProperties limits) throws Exception {
    AuthenticationEntryPoint unauthorized = (req, res, e) -> {
      res.setHeader("WWW-Authenticate", "Bearer");
      errors.write(req, res, ErrorCode.UNAUTHORIZED, null);
    };
    AccessDeniedHandler forbidden = (req, res, e) -> errors.write(req, res, ErrorCode.FORBIDDEN, null);

    return http
        .csrf(AbstractHttpConfigurer::disable) // bearer tokens only, the API reads no cookies
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(a -> a
            .requestMatchers("/actuator/health/**", "/actuator/prometheus", "/v3/api-docs/**", "/swagger-ui/**",
                "/swagger-ui.html").permitAll()
            .requestMatchers("/api/internal/**").permitAll() // checked against the internal token in the handler
            .requestMatchers(HttpMethod.POST, "/api/payments/webhooks/**").permitAll() // HMAC-verified in the handler
            .requestMatchers(HttpMethod.GET, "/api/shop", "/api/products/**", "/api/categories/**", "/api/search/**")
                .permitAll()
            .requestMatchers("/api/platform/**").hasRole("PLATFORM_ADMIN")
            .requestMatchers("/api/admin/inventory/**", "/api/admin/orders/**").hasAnyRole(SHOP_ADMIN, SHOP_STAFF)
            .requestMatchers("/api/admin/**").hasRole(SHOP_ADMIN)
            .anyRequest().authenticated())
        .oauth2ResourceServer(o -> o
            .jwt(j -> j.jwtAuthenticationConverter(new KeycloakJwtConverter()))
            .authenticationEntryPoint(unauthorized)
            .accessDeniedHandler(forbidden))
        .exceptionHandling(e -> e.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
        .addFilterBefore(new TenantTokenFilter(), AuthorizationFilter.class)
        .addFilterBefore(new RateLimitFilter(limiter, limits, errors), AuthorizationFilter.class)
        .build();
  }
}
