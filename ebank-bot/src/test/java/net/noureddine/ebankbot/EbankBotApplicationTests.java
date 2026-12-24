package net.noureddine.ebankbot;

import org.junit.jupiter.api.Test;
import net.noureddine.ebankbot.support.TestJwtConfig;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = {
        "spring.ai.mcp.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "eureka.client.enabled=false",
        "telegram.token=YOUR_TELEGRAM_TOKEN",
        "spring.ai.google.genai.api-key=test-key"
})
@Import(TestJwtConfig.class)
class EbankBotApplicationTests {

    @TestConfiguration
    static class TestMcpConfig {
        @Bean
        ToolCallbackProvider toolCallbackProvider() {
            return () -> new ToolCallback[0];
        }
    }

    @Test
    void contextLoads() {
    }

}
