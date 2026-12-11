package dk.kimloc.accessapi.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

// Each endpoint has a specific role; anything not listed remains denied.
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        JwtAuthenticationConverter jwtConverter = new JwtAuthenticationConverter();
        jwtConverter.setJwtGrantedAuthoritiesConverter(new KeycloakRoleConverter());

        // Bearer-token API, not a cookie-based session.
        http.csrf(csrf -> csrf.disable());
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health", "/error").permitAll()
                .requestMatchers(HttpMethod.GET, "/datasets").hasAnyRole("researcher", "case_officer")
                .requestMatchers(HttpMethod.POST, "/applications").hasRole("researcher")
                .requestMatchers(HttpMethod.GET, "/applications").hasRole("researcher")
                .requestMatchers(HttpMethod.GET, "/applications/queue").hasRole("case_officer")
                .requestMatchers(HttpMethod.POST, "/applications/{id}/decision").hasRole("case_officer")
                .anyRequest().denyAll());

        // Keep signature, issuer, audience and expiry validation configured by the resource server.
        http.oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter)));
        return http.build();
    }
}
