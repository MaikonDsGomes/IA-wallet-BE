package com.wallet.md.infrastructure.config;

import com.wallet.md.infrastructure.security.JwtAuthenticationEntryPoint;
import com.wallet.md.infrastructure.security.JwtAuthenticationFilter;
import com.wallet.md.infrastructure.security.KeycloakTokens;
import com.wallet.md.infrastructure.security.OidcAccountService;
import com.wallet.md.payment.CheckoutService;
import com.wallet.md.presentation.utils.AuthUtils;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.core.userdetails.UserDetails;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;
    private final JwtAuthenticationEntryPoint entryPoint;
    private final CheckoutService checkoutService;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
            @Value("${identity.issuer:}") String issuer,
            @Value("${identity.audience:investwallet-api}") String audience,
            ObjectProvider<OidcAccountService> oidcAccounts) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> {})
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(entryPoint)
                )
                .authorizeHttpRequests(auth -> {
                    auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    if (issuer.isBlank()) {
                        auth.requestMatchers("/api/v1/auth/**").permitAll();
                    } else {
                        auth.requestMatchers("/api/v1/auth/**").denyAll();
                        auth.requestMatchers(HttpMethod.PATCH, "/api/v1/usuarios/perfil/senha").denyAll();
                    }
                    auth.requestMatchers("/api/v1/public/**").permitAll()
                            .requestMatchers("/swagger-ui/**", "/api-docs/**", "/swagger-ui.html").permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/v1/usuarios/me").authenticated()
                            .requestMatchers(HttpMethod.GET, "/api/v1/usuarios", "/api/v1/usuarios/*").hasRole("ADMIN")
                            .requestMatchers(HttpMethod.DELETE, "/api/v1/usuarios/**").hasRole("ADMIN")
                            .requestMatchers("/api/v1/carteira/**").access((authentication, context) -> {
                                var principal = authentication.get().getPrincipal();
                                return new AuthorizationDecision(principal instanceof UserDetails user
                                        && checkoutService.access(AuthUtils.extractUserId(user)).active());
                            })
                            .anyRequest().authenticated();
                });
        if (issuer.isBlank()) {
            http.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        } else {
            var accounts = oidcAccounts.getObject();
            http.oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt
                    .decoder(KeycloakTokens.decoder(issuer, audience))
                    .jwtAuthenticationConverter(accounts::authenticate)));
        }
        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
