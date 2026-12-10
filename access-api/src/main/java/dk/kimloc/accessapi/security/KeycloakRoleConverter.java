package dk.kimloc.accessapi.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

// Keycloak puts realm roles in the claim "realm_access.roles".
// Spring Security does not read that claim by default, so this class
// converts each role into a Spring authority named "ROLE_<role>".
public class KeycloakRoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        // The list we fill and return
        List<GrantedAuthority> authorities = new ArrayList<>();

        // Read the "realm_access" claim, e.g. {"roles": ["researcher"]}
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");

        // No realm_access claim means the user has no roles
        if (realmAccess == null) {
            return authorities;
        }

        // Get the "roles" list inside realm_access
        Object rolesObject = realmAccess.get("roles");

        // Only continue if it really is a list
        if (rolesObject instanceof List<?> roles) {
            // Turn each role into an authority, e.g. "researcher" -> "ROLE_researcher"
            for (Object role : roles) {
                authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            }
        }

        return authorities;
    }
}
