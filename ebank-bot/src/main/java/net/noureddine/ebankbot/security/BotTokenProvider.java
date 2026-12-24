package net.noureddine.ebankbot.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * Obtient et met en cache un jeton OAuth2 (grant client_credentials) pour le
 * compte technique Keycloak du bot. Ce jeton porte le role realm BOT et permet
 * d'appeler les serveurs MCP ainsi que les endpoints internes de verification
 * Telegram.
 */
@Component
public class BotTokenProvider {

    private static final long EXPIRY_SAFETY_MARGIN_SECONDS = 30;

    private final RestClient restClient;
    private final String tokenUri;
    private final String clientId;
    private final String clientSecret;

    private volatile String cachedToken;
    private volatile Instant cachedExpiresAt = Instant.EPOCH;

    public BotTokenProvider(
            Optional<RestClient.Builder> restClientBuilder,
            @Value("${ebank.bot.keycloak.token-uri:http://localhost:8180/realms/ebank/protocol/openid-connect/token}")
            String tokenUri,
            @Value("${ebank.bot.keycloak.client-id:ebank-bot}") String clientId,
            @Value("${ebank.bot.keycloak.client-secret:${EBANK_BOT_CLIENT_SECRET:ebank-bot-secret}}")
            String clientSecret) {
        this.restClient = restClientBuilder.orElseGet(RestClient::builder).build();
        this.tokenUri = tokenUri;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    public synchronized String getAccessToken() {
        Instant now = Instant.now();
        String token = cachedToken;
        if (token != null && now.isBefore(cachedExpiresAt)) {
            return token;
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);

        Map<String, Object> response = restClient.post()
                .uri(tokenUri)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .body(form)
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {
                });

        if (response == null || !(response.get("access_token") instanceof String accessToken)
                || accessToken.isBlank()) {
            throw new IllegalStateException(
                    "Reponse Keycloak invalide : access_token absent pour le compte technique du bot.");
        }

        long expiresInSeconds = resolveExpiresIn(response.get("expires_in"));
        this.cachedToken = accessToken;
        this.cachedExpiresAt = now
                .plusSeconds(expiresInSeconds)
                .minusSeconds(EXPIRY_SAFETY_MARGIN_SECONDS);
        return accessToken;
    }

    private static long resolveExpiresIn(Object rawValue) {
        if (rawValue instanceof Number number) {
            return Math.max(60L, number.longValue());
        }
        if (rawValue instanceof String text && !text.isBlank()) {
            try {
                return Math.max(60L, Long.parseLong(text.trim()));
            } catch (NumberFormatException ignored) {
                // Valeur par defaut ci-dessous.
            }
        }
        return 60L;
    }
}
