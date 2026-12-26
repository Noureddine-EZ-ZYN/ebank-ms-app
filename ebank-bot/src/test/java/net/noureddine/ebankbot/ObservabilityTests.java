package net.noureddine.ebankbot;

import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import net.noureddine.ebankbot.agents.EbankAIAgent;
import net.noureddine.ebankbot.controllers.EbankChatbotController;
import net.noureddine.ebankbot.exceptions.CreditServiceUnavailableException;
import net.noureddine.ebankbot.observability.TraceContext;
import net.noureddine.ebankbot.observability.TraceIdFilter;
import net.noureddine.ebankbot.security.BotMcpClientConfig;
import net.noureddine.ebankbot.security.BotTokenProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.lang.reflect.Method;
import java.net.URI;
import java.net.http.HttpRequest;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ObservabilityTests {

    @AfterEach
    void clearTraceContext() {
        TraceContext.clear();
    }

    @Test
    void traceIdFilterUsesIncomingHeaderAndPublishesItInMdc() throws Exception {
        String traceId = "0123456789abcdef0123456789abcdef";
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/chat");
        request.addHeader(TraceContext.TRACE_ID_HEADER, traceId);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> mdcInsideRequest = new AtomicReference<>();

        new TraceIdFilter().doFilter(request, response,
                (req, res) -> mdcInsideRequest.set(MDC.get(TraceContext.MDC_TRACE_ID)));

        assertEquals(traceId, response.getHeader(TraceContext.TRACE_ID_HEADER));
        assertEquals(traceId, mdcInsideRequest.get());
        assertNull(MDC.get(TraceContext.MDC_TRACE_ID));
    }

    @Test
    void traceIdFilterAcceptsW3cTraceparentAndGeneratesWhenInvalid() throws Exception {
        String traceId = "fedcba9876543210fedcba9876543210";
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/chat");
        request.addHeader(TraceContext.TRACEPARENT_HEADER,
                "00-" + traceId + "-00f067aa0ba902b7-01");
        MockHttpServletResponse response = new MockHttpServletResponse();
        new TraceIdFilter().doFilter(request, response, (req, res) -> {
        });
        assertEquals(traceId, response.getHeader(TraceContext.TRACE_ID_HEADER));

        MockHttpServletRequest invalidRequest = new MockHttpServletRequest("GET", "/chat");
        invalidRequest.addHeader(TraceContext.TRACE_ID_HEADER, "not-a-trace-id");
        MockHttpServletResponse invalidResponse = new MockHttpServletResponse();
        new TraceIdFilter().doFilter(invalidRequest, invalidResponse, (req, res) -> {
        });
        assertTrue(invalidResponse.getHeader(TraceContext.TRACE_ID_HEADER)
                .matches("[0-9a-f]{32}"));
    }

    @Test
    void mcpRequestCustomizerAddsBotBearerAndTraceHeaders() {
        BotTokenProvider tokenProvider = mock(BotTokenProvider.class);
        when(tokenProvider.getAccessToken()).thenReturn("bot-token");
        McpSyncHttpClientRequestCustomizer customizer =
                new BotMcpClientConfig().botAuthorizationCustomizer(tokenProvider);
        String traceId = "00112233445566778899aabbccddeeff";

        HttpRequest.Builder builder;
        TraceContext.set(traceId);
        try {
            builder = HttpRequest.newBuilder(URI.create("http://localhost:8059/mcp"));
            customizer.customize(builder, "POST", URI.create("http://localhost:8059/mcp"), "{}", null);
        } finally {
            TraceContext.clear();
        }

        HttpRequest request = builder.build();
        assertEquals("Bearer bot-token", request.headers().firstValue(HttpHeaders.AUTHORIZATION).orElseThrow());
        assertEquals(traceId, request.headers().firstValue(TraceContext.TRACE_ID_HEADER).orElseThrow());
        String traceparent = request.headers().firstValue(TraceContext.TRACEPARENT_HEADER).orElseThrow();
        assertTrue(traceparent.startsWith("00-" + traceId + "-"));
        assertTrue(traceparent.endsWith("-01"));
    }

    @Test
    void creditServiceUnavailableReturnsFriendly503WithTechnicalReference() throws Exception {
        String traceId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        EbankAIAgent agent = mock(EbankAIAgent.class);
        when(agent.chat("Je veux un crédit", "conv-1"))
                .thenThrow(new CreditServiceUnavailableException(traceId, new RuntimeException("Connection refused")));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new EbankChatbotController(agent)).build();

        mockMvc.perform(get("/chat")
                        .param("query", "Je veux un crédit")
                        .param("conversationId", "conv-1"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType("text/plain;charset=UTF-8"))
                .andExpect(header().string(TraceContext.TRACE_ID_HEADER, traceId))
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "30"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "Le service de crédit est momentanément indisponible")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "Votre demande n'a pas été enregistrée")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(traceId)));
    }

    @Test
    void creditToolTransportFailureIsMappedToCreditServiceUnavailable() throws Exception {
        ChatMemory chatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .build();
        ChatModel chatModel = mock(ChatModel.class);
        EbankAIAgent agent = new EbankAIAgent(
                ChatClient.builder(chatModel),
                chatMemory,
                () -> new ToolCallback[0]);

        ToolCallback failingCreditTool = new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return DefaultToolDefinition.builder()
                        .name("credit_getCreditRequestsByCustomer")
                        .description("list credit requests")
                        .inputSchema("{}")
                        .build();
            }

            @Override
            public String call(String toolInput) {
                throw new RuntimeException(new java.net.ConnectException("Connection refused"));
            }
        };

        Method wrapMethod = EbankAIAgent.class.getDeclaredMethod("wrapCreditTool", ToolCallback.class);
        wrapMethod.setAccessible(true);
        ToolCallback wrapped = (ToolCallback) wrapMethod.invoke(agent, failingCreditTool);

        String traceId = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
        TraceContext.set(traceId);
        CreditServiceUnavailableException exception = assertThrows(
                CreditServiceUnavailableException.class,
                () -> wrapped.call("{}", new ToolContext(Map.of())));

        assertEquals(traceId, exception.traceId());
        assertTrue(exception.userMessage().contains(traceId));
        assertNotNull(exception.getCause());
    }

    @Test
    void terminatedMcpSessionIsMappedToCreditServiceUnavailable() throws Exception {
        ChatMemory chatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .build();
        ChatModel chatModel = mock(ChatModel.class);
        EbankAIAgent agent = new EbankAIAgent(
                ChatClient.builder(chatModel),
                chatMemory,
                () -> new ToolCallback[0]);

        ToolCallback terminatedSessionTool = new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return DefaultToolDefinition.builder()
                        .name("credit_getCreditRequestsByCustomer")
                        .description("list credit requests")
                        .inputSchema("{}")
                        .build();
            }

            @Override
            public String call(String toolInput) {
                throw new RuntimeException(new RuntimeException("MCP session with server terminated"));
            }
        };

        Method wrapMethod = EbankAIAgent.class.getDeclaredMethod("wrapCreditTool", ToolCallback.class);
        wrapMethod.setAccessible(true);
        ToolCallback wrapped = (ToolCallback) wrapMethod.invoke(agent, terminatedSessionTool);

        String traceId = "cccccccccccccccccccccccccccccccc";
        TraceContext.set(traceId);
        CreditServiceUnavailableException exception = assertThrows(
                CreditServiceUnavailableException.class,
                () -> wrapped.call("{}", new ToolContext(Map.of())));

        assertEquals(traceId, exception.traceId());
        assertTrue(exception.userMessage().contains("indisponible"));
        assertTrue(exception.userMessage().contains(traceId));
    }
}
