package net.noureddine.ebankbot.telegram;

import net.noureddine.ebankbot.security.BotTokenProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@Service
public class CustomerLinkClient {
    private final RestClient restClient;
    private final BotTokenProvider tokenProvider;

    public CustomerLinkClient(
            @Value("${customer.service.url:http://localhost:8056}") String customerServiceUrl,
            BotTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
        this.restClient = RestClient.builder()
                .baseUrl(customerServiceUrl)
                .build();
    }

    public Optional<LinkedCustomerInfo> findByTelegramChatId(Long chatId) {
        try {
            LinkedCustomerInfo info = restClient.get()
                    .uri("/telegram-links/by-chat/{chatId}", chatId)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .body(LinkedCustomerInfo.class);
            if (info != null && info.linked()) {
                return Optional.of(info);
            }
            return Optional.empty();
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    public LinkedCustomerInfo verifyLinkCode(String code, Long chatId, String username, String displayName) {
        Map<String, Object> body = new HashMap<>();
        body.put("code", code);
        body.put("telegramChatId", chatId);
        body.put("telegramUsername", username);
        body.put("telegramDisplayName", displayName);

        return restClient.post()
                .uri("/telegram-links/verify")
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .body(body)
                .retrieve()
                .body(LinkedCustomerInfo.class);
    }

    public void unlinkByChatId(Long chatId) {
        restClient.delete()
                .uri("/telegram-links/by-chat/{chatId}", chatId)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .retrieve()
                .toBodilessEntity();
    }

    private String bearer() {
        return "Bearer " + tokenProvider.getAccessToken();
    }
}
