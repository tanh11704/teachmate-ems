package com.ems.teachmate.identity.infrastructure.config;

import com.ems.teachmate.identity.infrastructure.security.token.ActiveSessionJwtValidator;
import com.ems.teachmate.identity.infrastructure.security.token.JwtAuthoritiesConverter;
import com.ems.teachmate.identity.infrastructure.security.web.VietnameseSecurityProblemWriter;
import com.ems.teachmate.platform.security.RateLimitFilter;
import com.ems.teachmate.platform.security.RateLimiter;
import com.ems.teachmate.telemetry.infrastructure.config.TelemetryProperties;
import com.ems.teachmate.telemetry.presentation.TelemetryBodyLimitFilter;
import com.ems.teachmate.tenancy.infrastructure.web.TenantContextFilter;
import com.ems.teachmate.tenancy.infrastructure.web.TenantProblemWriter;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(TelemetryProperties.class)
class SecurityConfiguration {
  @Bean
  SecretKey jwtKey(@Value("${AUTH_JWT_SECRET:}") String encoded, Environment environment) {
    if (encoded.isBlank() && environment.acceptsProfiles(Profiles.of("test"))) {
      byte[] bytes = new byte[32];
      new SecureRandom().nextBytes(bytes);
      return new SecretKeySpec(bytes, "HmacSHA256");
    }
    if (encoded.isBlank())
      throw new IllegalStateException("Biến AUTH_JWT_SECRET chưa được cấu hình");
    byte[] bytes;
    try {
      bytes = Base64.getDecoder().decode(encoded);
    } catch (IllegalArgumentException exception) {
      throw new IllegalStateException("AUTH_JWT_SECRET phải là chuỗi Base64 hợp lệ", exception);
    }
    if (bytes.length < 32)
      throw new IllegalStateException("AUTH_JWT_SECRET phải chứa ít nhất 32 byte ngẫu nhiên");
    return new SecretKeySpec(bytes, "HmacSHA256");
  }

  @Bean
  JwtEncoder jwtEncoder(SecretKey key) {
    return new NimbusJwtEncoder(new ImmutableSecret<>(key));
  }

  @Bean
  JwtDecoder jwtDecoder(SecretKey key, ActiveSessionJwtValidator activeSession) {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<Jwt>(
            JwtValidators.createDefaultWithIssuer("teachmate"), activeSession));
    return decoder;
  }

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      VietnameseSecurityProblemWriter securityProblems,
      TenantProblemWriter tenantProblems,
      JwtAuthoritiesConverter authoritiesConverter,
      RateLimiter rateLimiter,
      ObjectMapper objectMapper,
      TelemetryProperties telemetry,
      @Value("${teachmate.api-protection.rate-limit.telemetry-capacity:60}") int telemetryCapacity,
      @Value("${teachmate.api-protection.rate-limit.general-capacity:240}") int generalCapacity,
      @Value("${teachmate.api-protection.rate-limit.auth-capacity:30}") int authCapacity,
      @Value("${teachmate.api-protection.rate-limit.session-capacity:300}") int sessionCapacity,
      @Value("${teachmate.api-protection.rate-limit.window:PT1M}") Duration rateLimitWindow,
      @Value("${teachmate.api.prefix}") String apiPrefix)
      throws Exception {
    http.csrf(csrf -> csrf.disable())
        .cors(Customizer.withDefaults())
        .headers(
            headers ->
                headers
                    .contentSecurityPolicy(
                        csp ->
                            csp.policyDirectives(
                                "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"))
                    .addHeaderWriter(new StaticHeadersWriter("Referrer-Policy", "no-referrer"))
                    .addHeaderWriter(
                        new StaticHeadersWriter(
                            "Permissions-Policy",
                            "camera=(), microphone=(), geolocation=(), payment=()")))
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            requests ->
                requests
                    .requestMatchers(
                        HttpMethod.POST,
                        apiPrefix + "/auth/register",
                        apiPrefix + "/auth/email-verifications/confirm",
                        apiPrefix + "/auth/email-verifications/resend",
                        apiPrefix + "/auth/login",
                        apiPrefix + "/auth/google",
                        apiPrefix + "/auth/token",
                        apiPrefix + "/auth/refresh",
                        apiPrefix + "/auth/logout")
                    .permitAll()
                    .requestMatchers("/actuator/health", "/actuator/health/**", "/error")
                    .permitAll()
                    .requestMatchers(HttpMethod.GET, apiPrefix + "/media/*/content")
                    .permitAll()
                    .requestMatchers(HttpMethod.GET, "/profile-defaults/**")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .exceptionHandling(
            errors ->
                errors
                    .authenticationEntryPoint(securityProblems)
                    .accessDeniedHandler(securityProblems))
        .oauth2ResourceServer(
            resource ->
                resource
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(authoritiesConverter))
                    .authenticationEntryPoint(securityProblems)
                    .accessDeniedHandler(securityProblems))
        .addFilterAfter(
            new RateLimitFilter(
                rateLimiter,
                objectMapper,
                apiPrefix,
                generalCapacity,
                authCapacity,
                sessionCapacity,
                telemetryCapacity,
                rateLimitWindow),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(
                PathPatternRequestMatcher.withDefaults()
                    .matcher(HttpMethod.POST, apiPrefix + "/telemetry/batch"),
                tenantProblems),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TelemetryBodyLimitFilter(apiPrefix, telemetry.maxBatchBytes(), objectMapper),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(apiPrefix + "/guardian-links", tenantProblems),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(apiPrefix + "/consent", tenantProblems),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(apiPrefix + "/subscription/entitlement", tenantProblems),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(apiPrefix + "/classrooms", tenantProblems),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(apiPrefix + "/organizations/", tenantProblems),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(apiPrefix + "/question-imports", tenantProblems),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(apiPrefix + "/marketplace/question-packs", tenantProblems),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(apiPrefix + "/questions", tenantProblems),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(apiPrefix + "/notifications", tenantProblems),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(apiPrefix + "/assessments", tenantProblems),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(
                apiPrefix + "/student-assignments", tenantProblems, "ASSESSMENT_ACCESS_DENIED"),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(
                apiPrefix + "/attempts", tenantProblems, "ASSESSMENT_ACCESS_DENIED"),
            BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new TenantContextFilter(apiPrefix + "/curriculum/", tenantProblems),
            BearerTokenAuthenticationFilter.class);
    return http.build();
  }

  @Bean
  CorsConfigurationSource corsConfigurationSource(
      @Value(
              "${AUTH_ALLOWED_ORIGINS:http://localhost:5173,http://localhost:5174,http://localhost:5175,http://localhost:5176}")
          String origins,
      @Value("${teachmate.api.prefix}") String apiPrefix) {
    CorsConfiguration config = new CorsConfiguration();
    List<String> allowedOrigins =
        Arrays.stream(origins.split(","))
            .map(String::trim)
            .filter(value -> !value.isBlank())
            .toList();
    if (allowedOrigins.isEmpty()
        || allowedOrigins.stream()
            .anyMatch(
                value ->
                    value.contains("*")
                        || !(value.startsWith("https://")
                            || value.startsWith("http://localhost")))) {
      throw new IllegalStateException(
          "AUTH_ALLOWED_ORIGINS phải là danh sách origin HTTPS chính xác; chỉ localhost được dùng HTTP");
    }
    config.setAllowedOrigins(allowedOrigins);
    config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
    config.setAllowedHeaders(
        List.of(
            "Authorization", "Content-Type", "Idempotency-Key", "X-Correlation-ID", "X-Tenant-Id"));
    config.setExposedHeaders(
        List.of("X-Correlation-ID", "X-RateLimit-Limit", "Retry-After", "Content-Disposition"));
    config.setAllowCredentials(true);
    config.setMaxAge(3600L);
    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration(apiPrefix + "/**", config);
    return source;
  }
}
