package com.clinic.cms.common.security;

import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Deny-by-default. Public: health, API docs and the auth endpoints (login/refresh/logout).
 * Everything else needs a valid bearer access token; permissions are checked per endpoint
 * with {@code @PreAuthorize}.
 */
@Configuration
@EnableMethodSecurity
class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, JwtAuthoritiesConverter authorities,
                                    AuthProperties authProperties) throws Exception {
        JwtAuthenticationConverter jwtConverter = new JwtAuthenticationConverter();
        jwtConverter.setJwtGrantedAuthoritiesConverter(authorities);

        return http
                // Stateless bearer-token API: no ambient credentials, so no CSRF surface.
                // The refresh cookie endpoint gets its own protection in step 4.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**", "/swagger-ui.html",
                                "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/api/v1/auth/login", "/api/v1/auth/refresh",
                                "/api/v1/auth/logout").permitAll()
                        // Second layer for routes that take a body: @PreAuthorize runs after the body is
                        // validated, so without this a forbidden caller would be told what is wrong with
                        // the request (400) instead of being refused (403). The matrix test keeps both in step.
                        .requestMatchers(HttpMethod.POST, "/api/v1/patients").hasAuthority("PATIENT_WRITE")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/patients/*").hasAuthority("PATIENT_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/patients/*/archive",
                                "/api/v1/patients/*/restore").hasAuthority("PATIENT_ARCHIVE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/patients/*/allergies", "/api/v1/patients/*/alerts")
                                .hasAuthority("ALLERGY_WRITE")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/patients/*/allergies/*", "/api/v1/patients/*/alerts/*")
                                .hasAuthority("ALLERGY_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/patients/*/consents").hasAuthority("CONSENT_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/appointments", "/api/v1/appointments/*/reschedule",
                                "/api/v1/appointments/*/cancel").hasAuthority("APPOINTMENT_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/appointments/*/no-show", "/api/v1/appointments/*/check-in",
                                "/api/v1/appointments/walk-in").hasAuthority("APPOINTMENT_CHECKIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/providers/*/working-hours")
                                .hasAuthority("SCHEDULE_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/providers/*/time-off").hasAuthority("SCHEDULE_WRITE")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/providers/*/time-off/*").hasAuthority("SCHEDULE_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/users", "/api/v1/users/*/deactivate",
                                "/api/v1/users/*/activate", "/api/v1/users/*/reset-password").hasAuthority("USER_WRITE")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/users/*").hasAuthority("USER_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/billing/patients/*/charges",
                                "/api/v1/billing/patients/*/refunds", "/api/v1/billing/entries/*/reverse", "/api/v1/billing/visits/*/invoice").hasAuthority("BILLING_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/billing/patients/*/payments")
                                .hasAnyAuthority("BILLING_WRITE", "PAYMENT_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/visits/*/assessments").hasAuthority("TRIAGE_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/visits/*/consultation/start",
                                "/api/v1/visits/*/consultation/complete", "/api/v1/visits/*/consultation/addenda")
                                .hasAuthority("CONSULT_WRITE")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/visits/*/consultation").hasAuthority("CONSULT_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/visits/*/lab-orders", "/api/v1/lab/orders/*/cancel")
                                .hasAuthority("LAB_ORDER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/lab/orders/*/collect").hasAuthority("LAB_COLLECT")
                        .requestMatchers(HttpMethod.POST, "/api/v1/lab/orders/*/result").hasAuthority("LAB_RESULT")
                        .requestMatchers(HttpMethod.POST, "/api/v1/lab/orders/*/verify").hasAuthority("LAB_VERIFY")
                        .requestMatchers(HttpMethod.POST, "/api/v1/visits/*/prescriptions", "/api/v1/pharmacy/prescriptions/*/cancel")
                                .hasAuthority("RX_WRITE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/pharmacy/prescription-items/*/dispense").hasAuthority("PHARMACY_DISPENSE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/pharmacy/stock/receive", "/api/v1/pharmacy/stock/batches/*/adjust")
                                .hasAuthority("PHARMACY_STOCK")
                        .anyRequest().authenticated())
                .addFilterBefore(new AuthRateLimitFilter(authProperties), BearerTokenAuthenticationFilter.class)
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwtConverter)))
                .build();
    }

    /**
     * Credentials are verified by our own login service, not Spring's form login. Declaring this
     * bean stops Spring Boot generating a throw-away "user" with a password printed to the log.
     */
    @Bean
    UserDetailsService noInMemoryUsers() {
        return username -> {
            throw new UsernameNotFoundException("Not supported");
        };
    }
}
