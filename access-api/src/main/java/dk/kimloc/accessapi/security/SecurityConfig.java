package dk.kimloc.accessapi.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

// Security rules for the API: who may call which endpoint
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        // Use our converter so Keycloak realm roles become Spring roles
        JwtAuthenticationConverter jwtConverter = new JwtAuthenticationConverter();
        jwtConverter.setJwtGrantedAuthoritiesConverter(new KeycloakRoleConverter());

        // CSRF protection is for browser sessions with cookies; this API uses Bearer tokens only
        http.csrf(csrf -> csrf.disable());

        // No server-side sessions: every request must carry its own token
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        // Access rules, checked from top to bottom
        http.authorizeHttpRequests(auth -> auth
                // Health check and error page are open (monitoring and readable error responses)
                .requestMatchers("/actuator/health", "/error").permitAll()
                // Only researchers may submit applications (least privilege)
                .requestMatchers(HttpMethod.POST, "/applications").hasRole("researcher")
                // Nye endpoints skal have en eksplicit adgangsregel.
                .anyRequest().denyAll());

        // Validate incoming JWTs (signature, issuer, audience, expiry) and apply our role mapping
        http.oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter)));

        return http.build();
    }
}
