package net.noureddine.ebankbot.telegram;

import com.sun.net.httpserver.HttpServer;
import net.noureddine.ebankbot.security.BotTokenProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomerLinkClientTest {

    private HttpServer server;
    private final AtomicReference<String> capturedAuthorization = new AtomicReference<>();
    private final AtomicReference<String> capturedPath = new AtomicReference<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            capturedAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            capturedPath.set(exchange.getRequestURI().getPath());
            byte[] body = ("{\"customerId\":1,\"customerName\":\"Mohammed\","
                    + "\"customerEmail\":\"Mohammed@gmail.com\",\"linked\":true,"
                    + "\"telegramChatId\":42,\"telegramUsername\":\"mohammed_tg\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void sendsTechnicalBotBearerTokenToCustomerService() {
        BotTokenProvider tokenProvider = mock(BotTokenProvider.class);
        when(tokenProvider.getAccessToken()).thenReturn("bot-token");
        CustomerLinkClient client = new CustomerLinkClient(
                "http://127.0.0.1:" + server.getAddress().getPort(), tokenProvider);

        Optional<LinkedCustomerInfo> result = client.findByTelegramChatId(42L);

        assertTrue(result.isPresent());
        assertEquals(1L, result.get().customerId());
        assertEquals("/telegram-links/by-chat/42", capturedPath.get());
        assertEquals("Bearer bot-token", capturedAuthorization.get());
    }
}
