package net.noureddine.ebankbot.telegram;

import net.noureddine.ebankbot.agents.EbankAIAgent;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TelegramBotAndAgentTest {

    @Test
    void unlinkedUserReceivesLinkInstructionsInsteadOfCallingAgent() {
        EbankAIAgent aiAgent = mock(EbankAIAgent.class);
        CustomerLinkClient linkClient = mock(CustomerLinkClient.class);
        when(linkClient.findByTelegramChatId(1001L)).thenReturn(Optional.empty());

        TelegramBot bot = new TelegramBot(aiAgent, linkClient, "YOUR_TELEGRAM_TOKEN", "ebank_bot");
        String reply = bot.handleIncomingText(1001L, "Je veux un crédit de 10000 MAD", "ali", "Ali");

        assertTrue(reply.contains("/link"));
        assertTrue(reply.contains("1001"));
        verifyNoInteractions(aiAgent);
    }

    @Test
    void linkCommandAndLinkedMessageDelegateToAuthenticatedAgent() {
        EbankAIAgent aiAgent = mock(EbankAIAgent.class);
        CustomerLinkClient linkClient = mock(CustomerLinkClient.class);
        LinkedCustomerInfo customer = new LinkedCustomerInfo(
                1L, "Mohammed", "Mohammed@gmail.com", true,
                2002L, "mohammed_tg", "Mohammed", null, null, null);

        when(linkClient.verifyLinkCode("EBK-123456", 2002L, "mohammed_tg", "Mohammed"))
                .thenReturn(customer);
        when(linkClient.findByTelegramChatId(2002L)).thenReturn(Optional.of(customer));
        when(aiAgent.chatForLinkedCustomer("Crédit 15000 sur 24 mois", "telegram-2002", customer))
                .thenReturn("Récapitulatif... Confirmez-vous ?");

        TelegramBot bot = new TelegramBot(aiAgent, linkClient, "YOUR_TELEGRAM_TOKEN", "ebank_bot");

        String linkReply = bot.handleIncomingText(2002L, "/link EBK-123456", "mohammed_tg", "Mohammed");
        assertTrue(linkReply.contains("Mohammed"));
        assertTrue(linkReply.contains("#1"));

        String chatReply = bot.handleIncomingText(2002L, "Crédit 15000 sur 24 mois", "mohammed_tg", "Mohammed");
        assertEquals("Récapitulatif... Confirmez-vous ?", chatReply);
        verify(aiAgent).chatForLinkedCustomer("Crédit 15000 sur 24 mois", "telegram-2002", customer);
    }

    @Test
    void submitCreditRequestToolWrapperBlocksWithoutConfirmationAndEnforcesCustomerIdAfterRecap() throws Exception {
        ChatMemory chatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .build();
        AtomicReference<String> forwardedInput = new AtomicReference<>();

        ToolCallback delegate = new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return DefaultToolDefinition.builder()
                        .name("credit_submitCreditRequest")
                        .description("submit credit")
                        .inputSchema("{}")
                        .build();
            }

            @Override
            public String call(String toolInput) {
                forwardedInput.set(toolInput);
                return "{\"id\":\"ref-999\",\"status\":\"PENDING\"}";
            }
        };

        ChatModel chatModel = mock(ChatModel.class);
        EbankAIAgent agent = new EbankAIAgent(
                ChatClient.builder(chatModel),
                chatMemory,
                () -> new ToolCallback[]{delegate}
        );

        Method wrapMethod = EbankAIAgent.class.getDeclaredMethod("wrapIfCreditSubmissionTool", ToolCallback.class);
        wrapMethod.setAccessible(true);
        ToolCallback wrapped = (ToolCallback) wrapMethod.invoke(agent, delegate);

        // Turn 1: No prior assistant recap -> blocked
        chatMemory.add("telegram-77", new UserMessage("Je veux 15000 sur 24 mois"));
        String blocked = wrapped.call(
                "{\"customerId\":99,\"amount\":15000,\"durationMonths\":24,\"type\":\"PERSONAL\",\"confirmed\":true}",
                new ToolContext(Map.of(
                        "conversationId", "telegram-77",
                        "authenticatedCustomerId", 1L,
                        "requireExplicitConfirmation", true,
                        "currentUserMessage", "Je veux 15000 sur 24 mois"
                ))
        );
        assertTrue(blocked.startsWith("CONFIRMATION_REQUISE"));

        // Turn 2: Assistant displayed recap & user confirmed -> allowed, customerId forced to 1
        chatMemory.add("telegram-77", new AssistantMessage("Récapitulatif : 15000 MAD sur 24 mois. Confirmez-vous ?"));
        chatMemory.add("telegram-77", new UserMessage("Oui, je confirme"));
        String allowed = wrapped.call(
                "{\"customerId\":99,\"amount\":15000,\"durationMonths\":24,\"type\":\"PERSONAL\",\"confirmed\":false}",
                new ToolContext(Map.of(
                        "conversationId", "telegram-77",
                        "authenticatedCustomerId", 1L,
                        "requireExplicitConfirmation", true,
                        "currentUserMessage", "Oui, je confirme"
                ))
        );
        assertTrue(allowed.contains("ref-999"));
        assertTrue(forwardedInput.get().contains("\"customerId\":1"));
        assertTrue(forwardedInput.get().contains("\"confirmed\":true"));
    }
}
