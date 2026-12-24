package net.noureddine.customerservice.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.Map;

public final class JwtCustomerClaims {

    public static final String CUSTOMER_ID_CLAIM = "customer_id";
    public static final String ROLE_CLIENT = "CLIENT";
    public static final String ROLE_ADVISOR = "CONSEILLER";
    public static final String ROLE_BOT = "BOT";

    private JwtCustomerClaims() {
    }

    public static boolean hasRealmRole(Jwt jwt, String role) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return false;
        }
        return roles.stream().anyMatch(role::equals);
    }

    public static Long requireCustomerId(Jwt jwt) {
        Object raw = jwt.getClaim(CUSTOMER_ID_CLAIM);
        if (raw instanceof Number number) {
            return number.longValue();
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
                // Chute vers l'exception ci-dessous.
            }
        }
        throw new AccessDeniedException(
                "Le jeton ne contient pas d'identifiant client (claim customer_id) valide.");
    }

    public static void ensureOwnerOrAdvisor(Jwt jwt, Long customerId) {
        if (hasRealmRole(jwt, ROLE_ADVISOR)) {
            return;
        }
        Long authenticatedCustomerId = requireCustomerId(jwt);
        if (!authenticatedCustomerId.equals(customerId)) {
            throw new AccessDeniedException(
                    "Vous ne pouvez acceder qu'a vos propres informations client.");
        }
    }

    /**
     * Le compte technique du bot (role BOT) est autorise a lire les fiches
     * client necessaires aux outils MCP (comptes, demandes de credit).
     */
    public static void ensureOwnerAdvisorOrBot(Jwt jwt, Long customerId) {
        if (hasRealmRole(jwt, ROLE_ADVISOR) || hasRealmRole(jwt, ROLE_BOT)) {
            return;
        }
        Long authenticatedCustomerId = requireCustomerId(jwt);
        if (!authenticatedCustomerId.equals(customerId)) {
            throw new AccessDeniedException(
                    "Vous ne pouvez acceder qu'a vos propres informations client.");
        }
    }
}
