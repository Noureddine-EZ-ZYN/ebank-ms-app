package net.noureddine.ebankbot.controllers;

import net.noureddine.ebankbot.agents.EbankAIAgent;
import net.noureddine.ebankbot.exceptions.CreditServiceUnavailableException;
import net.noureddine.ebankbot.observability.TraceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

@RestController
public class EbankChatbotController {

    private static final Logger log = LoggerFactory.getLogger(EbankChatbotController.class);
    private static final MediaType TEXT_PLAIN_UTF8 =
            new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8);

    private final EbankAIAgent ebankAIAgent;

    public EbankChatbotController(EbankAIAgent ebankAIAgent) {
        this.ebankAIAgent = ebankAIAgent;
    }

    @GetMapping(value = "/chat", produces = MediaType.TEXT_PLAIN_VALUE)
    public String chat(
            @RequestParam(name = "query", defaultValue = "Bonjour") String query,
            @RequestParam(name = "conversationId", defaultValue = "user123") String conversationId) {

        return ebankAIAgent.chat(query, conversationId);
    }

    @ExceptionHandler(CreditServiceUnavailableException.class)
    public ResponseEntity<String> handleCreditServiceUnavailable(CreditServiceUnavailableException exception) {
        log.error("Credit service unavailable, returning friendly 503 to client traceId={}",
                exception.traceId());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(TEXT_PLAIN_UTF8)
                .header(TraceContext.TRACE_ID_HEADER, exception.traceId())
                .header(HttpHeaders.RETRY_AFTER, "30")
                .body(exception.userMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<String> handleException(Exception e) {
        String traceId = TraceContext.currentTraceId();
        log.error("Unhandled error while processing chatbot request traceId={}", traceId, e);
        String reference = traceId == null ? "" : " (Référence technique : " + traceId + ")";
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        ResponseEntity.BodyBuilder response = ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .contentType(TEXT_PLAIN_UTF8);
        if (traceId != null) {
            response.header(TraceContext.TRACE_ID_HEADER, traceId);
        }
        return response.body("Erreur bot: " + message + reference);
    }
}
