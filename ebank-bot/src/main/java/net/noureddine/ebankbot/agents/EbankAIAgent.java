package net.noureddine.ebankbot.agents;

import net.noureddine.ebankbot.exceptions.CreditServiceUnavailableException;
import net.noureddine.ebankbot.observability.TraceContext;
import net.noureddine.ebankbot.telegram.LinkedCustomerInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class EbankAIAgent {
    private static final Logger log = LoggerFactory.getLogger(EbankAIAgent.class);
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final String CTX_CONVERSATION_ID = "conversationId";
    private static final String CTX_CUSTOMER_ID = "authenticatedCustomerId";
    private static final String CTX_REQUIRE_CONFIRMATION = "requireExplicitConfirmation";
    private static final String CTX_USER_MESSAGE = "currentUserMessage";

    private static final ThreadLocal<ExecutionContext> EXECUTION_CONTEXT = new ThreadLocal<>();

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;

    private record ExecutionContext(
            String conversationId,
            Long authenticatedCustomerId,
            boolean requireExplicitConfirmation,
            String currentUserMessage,
            String traceId
    ) {
    }

    public EbankAIAgent(ChatClient.Builder chatClientBuilder,
                        ChatMemory chatMemory,
                        ToolCallbackProvider tools) {
        this.chatMemory = chatMemory;
        ToolCallback[] guardedTools = Arrays.stream(tools.getToolCallbacks())
                .map(this::wrapCreditTool)
                .toArray(ToolCallback[]::new);

        this.chatClient = chatClientBuilder
                .defaultSystem(buildSystemPrompt(null))
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .defaultToolCallbacks(guardedTools)
                .build();
    }

    public String chat(String query, String conversationId) {
        String traceId = TraceContext.currentOrGenerate();
        return TraceContext.runWithTrace(traceId, () -> {
            EXECUTION_CONTEXT.set(new ExecutionContext(
                    conversationId, null, true, query == null ? "" : query, traceId));
            try {
                log.info("Chatbot request started conversationId={}", conversationId);
                String response = chatClient.prompt()
                        .system(buildSystemPrompt(null))
                        .user(query)
                        .advisors(advisorSpec ->
                                advisorSpec.param(ChatMemory.CONVERSATION_ID, conversationId)
                        )
                        .call()
                        .content();
                log.info("Chatbot request completed conversationId={}", conversationId);
                return response;
            } catch (CreditServiceUnavailableException e) {
                log.error("Chatbot request failed: credit service unavailable conversationId={} traceId={}",
                        conversationId, traceId);
                throw e;
            } finally {
                EXECUTION_CONTEXT.remove();
            }
        });
    }

    public String chatForLinkedCustomer(String query, String conversationId, LinkedCustomerInfo customer) {
        String traceId = TraceContext.currentOrGenerate();
        return TraceContext.runWithTrace(traceId, () -> {
            EXECUTION_CONTEXT.set(new ExecutionContext(
                    conversationId, customer.customerId(), true, query == null ? "" : query, traceId));
            try {
                log.info("Chatbot request started conversationId={} customerId={}",
                        conversationId, customer.customerId());
                String response = chatClient.prompt()
                        .system(buildSystemPrompt(customer))
                        .user(query)
                        .advisors(advisorSpec ->
                                advisorSpec.param(ChatMemory.CONVERSATION_ID, conversationId)
                        )
                        .call()
                        .content();
                log.info("Chatbot request completed conversationId={} customerId={}",
                        conversationId, customer.customerId());
                return response;
            } catch (CreditServiceUnavailableException e) {
                log.error("Chatbot request failed: credit service unavailable conversationId={} customerId={} traceId={}",
                        conversationId, customer.customerId(), traceId);
                throw e;
            } finally {
                EXECUTION_CONTEXT.remove();
            }
        });
    }

    private String buildSystemPrompt(LinkedCustomerInfo customer) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("""
                Tu es l'assistant intelligent E-Bank. Tu aides les clients en français à propos de leurs comptes bancaires, des informations clients et des demandes de crédit en utilisant uniquement les outils MCP disponibles.
                Si une information demandée n'existe pas dans les outils ou le contexte, réponds clairement sans inventer de données.

                RÈGLES STRICTES POUR LES DEMANDES DE CRÉDIT :
                1. Recueille les informations nécessaires :
                   - Le montant du crédit (strictement supérieur à 0).
                   - La durée du crédit en mois (entier entre 1 et 480).
                   - Le type de crédit (PERSONAL, AUTO ou MORTGAGE ; utilise PERSONAL par défaut si le client ne précise pas).
                2. Si le montant ou la durée manque, pose une question courte pour recueillir uniquement ce qui manque.
                3. Dès que tu connais le montant et la durée, affiche obligatoirement un RÉCAPITULATIF clair (Client, Montant, Durée en mois, Type de crédit) et demande une CONFIRMATION EXPLICITE (ex. : « Confirmez-vous le dépôt de cette demande de crédit ? (Oui / Non) »).
                4. N'appelle JAMAIS l'outil MCP submitCreditRequest avant d'avoir affiché le récapitulatif et reçu une confirmation explicite du client dans un message suivant, même si le client a tout donné en une seule phrase.
                5. Une fois que le client a explicitement confirmé (Oui, Je confirme, Valider, D'accord...), appelle l'outil MCP submitCreditRequest avec confirmed=true, puis renvoie clairement au client la référence exacte de sa demande (champ id retourné par l'outil) et son statut.
                """);

        if (customer != null) {
            prompt.append("\nIDENTITÉ E-BANK AUTHENTIFIÉE DU CLIENT CONNECTÉ (Telegram) :\n")
                    .append("- customerId: ").append(customer.customerId()).append('\n')
                    .append("- Nom: ").append(customer.customerName()).append('\n')
                    .append("- Email: ").append(customer.customerEmail()).append('\n')
                    .append("Utilise exclusivement ce customerId (").append(customer.customerId())
                    .append(") pour toutes les consultations et demandes de crédit de ce client.\n");
        }
        return prompt.toString();
    }

    private ToolCallback wrapCreditTool(ToolCallback delegate) {
        String toolName = delegate.getToolDefinition().name();
        String lowerName = toolName.toLowerCase(Locale.ROOT);
        if (!lowerName.contains("credit")) {
            return delegate;
        }
        if (lowerName.endsWith("submitcreditrequest")) {
            return wrapIfCreditSubmissionTool(delegate);
        }
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return delegate.getToolDefinition();
            }

            @Override
            public ToolMetadata getToolMetadata() {
                return delegate.getToolMetadata();
            }

            @Override
            public String call(String toolInput) {
                return executeCreditTool(delegate, toolInput, null, TraceContext.currentOrGenerate());
            }

            @Override
            public String call(String toolInput, ToolContext toolContext) {
                return executeCreditTool(delegate, toolInput, toolContext, TraceContext.currentOrGenerate());
            }
        };
    }

    private ToolCallback wrapIfCreditSubmissionTool(ToolCallback delegate) {
        String toolName = delegate.getToolDefinition().name();
        if (!toolName.endsWith("submitCreditRequest")) {
            return delegate;
        }
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return delegate.getToolDefinition();
            }

            @Override
            public ToolMetadata getToolMetadata() {
                return delegate.getToolMetadata();
            }

            @Override
            public String call(String toolInput) {
                return executeGuarded(delegate, toolInput, null);
            }

            @Override
            public String call(String toolInput, ToolContext toolContext) {
                return executeGuarded(delegate, toolInput, toolContext);
            }
        };
    }

    private String executeGuarded(ToolCallback delegate, String toolInput, ToolContext toolContext) {
        ExecutionContext execCtx = EXECUTION_CONTEXT.get();
        String conversationId;
        Long authenticatedCustomerId;
        boolean requireConfirmation;
        String currentUserMsg;
        String traceId;

        if (execCtx != null) {
            conversationId = execCtx.conversationId();
            authenticatedCustomerId = execCtx.authenticatedCustomerId();
            requireConfirmation = execCtx.requireExplicitConfirmation();
            currentUserMsg = execCtx.currentUserMessage();
            traceId = execCtx.traceId();
        } else {
            Map<String, Object> ctx = toolContext != null ? toolContext.getContext() : Map.of();
            conversationId = (String) ctx.get(CTX_CONVERSATION_ID);
            Object rawCust = ctx.get(CTX_CUSTOMER_ID);
            authenticatedCustomerId = rawCust instanceof Number n ? n.longValue() : null;
            requireConfirmation = Boolean.TRUE.equals(ctx.get(CTX_REQUIRE_CONFIRMATION));
            currentUserMsg = String.valueOf(ctx.getOrDefault(CTX_USER_MESSAGE, ""));
            traceId = TraceContext.currentOrGenerate();
        }

        if (requireConfirmation && !hasRecapAndConfirmation(conversationId, currentUserMsg)) {
            log.info("Blocked premature submitCreditRequest call for conversation {}", conversationId);
            return "CONFIRMATION_REQUISE: Vous devez d'abord afficher un récapitulatif complet de la demande (client, montant, durée, type) et attendre la confirmation explicite du client dans son message suivant avant d'appeler submitCreditRequest.";
        }

        String sanitizedInput = enforceAuthenticatedCustomer(toolInput, authenticatedCustomerId);
        return executeCreditTool(delegate, sanitizedInput, null, traceId);
    }

    private String executeCreditTool(ToolCallback delegate,
                                     String toolInput,
                                     ToolContext toolContext,
                                     String traceId) {
        String effectiveTraceId = traceId != null ? traceId : TraceContext.currentOrGenerate();
        String toolName = delegate.getToolDefinition().name();
        return TraceContext.runWithTrace(effectiveTraceId, () -> {
            try {
                log.info("MCP tool call started tool={}", toolName);
                String result = toolContext == null
                        ? delegate.call(toolInput)
                        : delegate.call(toolInput, toolContext);
                log.info("MCP tool call succeeded tool={}", toolName);
                return result;
            } catch (RuntimeException ex) {
                if (isServiceUnavailable(ex)) {
                    log.error("MCP tool call failed tool={} cause={} creditServiceUnavailable=true",
                            toolName, rootCauseSummary(ex));
                    throw new CreditServiceUnavailableException(effectiveTraceId, ex);
                }
                log.warn("MCP tool call failed tool={} cause={}", toolName, rootCauseSummary(ex));
                throw ex;
            }
        });
    }

    private boolean isServiceUnavailable(Throwable throwable) {
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable current = throwable;
        while (current != null && visited.add(current)) {
            String descriptor = (current.getClass().getSimpleName() + " " + current.getMessage())
                    .toLowerCase(Locale.ROOT);
            if (descriptor.contains("connectexception")
                    || descriptor.contains("connection refused")
                    || descriptor.contains("failed to connect")
                    || descriptor.contains("connection reset")
                    || descriptor.contains("connection timed out")
                    || descriptor.contains("request timed out")
                    || descriptor.contains("timeoutexception")
                    || descriptor.contains("mcptransport")
                    || descriptor.contains("mcp transport")
                    || descriptor.contains("transport error")
                    || descriptor.contains("session terminated")
                    || descriptor.contains("session with server terminated")
                    || descriptor.contains("service unavailable")
                    || descriptor.contains("no route to host")
                    || descriptor.contains("socketexception")
                    || descriptor.contains("closedchannel")
                    || descriptor.contains("localhost:8059")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private String rootCauseSummary(Throwable throwable) {
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable root = throwable;
        visited.add(root);
        while (root.getCause() != null && visited.add(root.getCause())) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return root.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }

    private boolean hasRecapAndConfirmation(String conversationId, String currentUserMsg) {
        if (conversationId == null || conversationId.isBlank()) {
            return false;
        }
        String lowerUser = currentUserMsg == null ? "" : currentUserMsg.toLowerCase(Locale.ROOT).trim();
        if (lowerUser.isEmpty() || lowerUser.startsWith("non") || lowerUser.contains("annul")) {
            return false;
        }

        return chatMemory.get(conversationId).stream()
                .filter(message -> message.getMessageType() == MessageType.ASSISTANT)
                .reduce((first, second) -> second)
                .map(Message::getText)
                .map(text -> text == null ? "" : text.toLowerCase(Locale.ROOT))
                .map(lowerAssistant -> lowerAssistant.contains("confirm")
                        || lowerAssistant.contains("récapitulatif")
                        || lowerAssistant.contains("recapitulatif"))
                .orElse(false);
    }

    private String enforceAuthenticatedCustomer(String toolInput, Long authenticatedCustomerId) {
        if (authenticatedCustomerId == null) {
            return toolInput;
        }
        try {
            JsonNode node = JSON_MAPPER.readTree(toolInput);
            if (node instanceof ObjectNode objectNode) {
                objectNode.put("customerId", authenticatedCustomerId);
                objectNode.put("confirmed", true);
                return JSON_MAPPER.writeValueAsString(objectNode);
            }
        } catch (Exception e) {
            log.warn("Could not rewrite customerId in toolInput: {}", e.getMessage());
        }
        return toolInput;
    }
}
