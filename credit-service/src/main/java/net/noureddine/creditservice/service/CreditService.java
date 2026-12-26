package net.noureddine.creditservice.service;

import net.noureddine.creditservice.entities.CreditRequest;
import net.noureddine.creditservice.entities.CreditStatus;
import net.noureddine.creditservice.events.CreditDomainEvent;
import net.noureddine.creditservice.events.CreditEvent;
import net.noureddine.creditservice.exceptions.CreditRequestAlreadyProcessedException;
import net.noureddine.creditservice.exceptions.CreditRequestNotFoundException;
import net.noureddine.creditservice.repository.CreditRequestRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class CreditService {
    private static final Logger log = LoggerFactory.getLogger(CreditService.class);

    private final CreditRequestRepository creditRequestRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final String creditCreatedTopic;
    private final String creditDecisionTopic;

    public CreditService(
            CreditRequestRepository creditRequestRepository,
            ApplicationEventPublisher eventPublisher,
            @Value("${ebank.kafka.topics.credit-created:credit-created-events}") String creditCreatedTopic,
            @Value("${ebank.kafka.topics.credit-decision:credit-decision-events}") String creditDecisionTopic) {
        this.creditRequestRepository = creditRequestRepository;
        this.eventPublisher = eventPublisher;
        this.creditCreatedTopic = creditCreatedTopic;
        this.creditDecisionTopic = creditDecisionTopic;
    }

    public List<CreditRequest> getAllCreditRequests(CreditStatus status) {
        return status == null
                ? creditRequestRepository.findAll()
                : creditRequestRepository.findByStatus(status);
    }

    @McpTool(description = "Find a credit request by its reference ID")
    public CreditRequest getCreditRequestById(
            @McpToolParam(description = "The credit request reference UUID") String id) {
        return creditRequestRepository.findById(id)
                .orElseThrow(() -> new CreditRequestNotFoundException(id));
    }

    @McpTool(description = "Get all credit requests submitted by a customer ID")
    public List<CreditRequest> getCreditRequestsByCustomer(
            @McpToolParam(description = "The E-Bank customer ID") Long customerId) {
        return creditRequestRepository.findByCustomerIdOrderByCreatedAtDesc(customerId);
    }

    @McpTool(description = "Submit a new credit request for an authenticated customer ONLY after the customer explicitly confirmed the summary. Returns the created CreditRequest containing the reference id.")
    @Transactional
    public CreditRequest submitCreditRequest(
            @McpToolParam(description = "The authenticated E-Bank customer ID") Long customerId,
            @McpToolParam(description = "The credit amount, strictly greater than 0") BigDecimal amount,
            @McpToolParam(description = "The credit duration in months, between 1 and 480") Integer durationMonths,
            @McpToolParam(description = "The credit type: PERSONAL, AUTO, or MORTGAGE (defaults to PERSONAL)") String type,
            @McpToolParam(description = "Must be true ONLY after the user explicitly confirmed the credit request summary") boolean confirmed) {
        if (!confirmed) {
            throw new IllegalArgumentException(
                    "Confirmation explicite requise avant de transmettre la demande de crédit.");
        }
        if (customerId == null || customerId <= 0) {
            throw new IllegalArgumentException("customerId invalide.");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Le montant du crédit doit être supérieur à 0.");
        }
        if (durationMonths == null || durationMonths < 1 || durationMonths > 480) {
            throw new IllegalArgumentException("La durée doit être comprise entre 1 et 480 mois.");
        }

        String normalizedType = (type == null || type.isBlank())
                ? "PERSONAL"
                : type.trim().toUpperCase(Locale.ROOT);

        CreditRequest request = CreditRequest.builder()
                .customerId(customerId)
                .amount(amount)
                .durationMonths(durationMonths)
                .type(normalizedType)
                .build();
        return createCreditRequest(request, "TELEGRAM");
    }

    @Transactional
    public CreditRequest createCreditRequest(CreditRequest creditRequest) {
        return createCreditRequest(creditRequest, "ANGULAR");
    }

    @Transactional
    public CreditRequest createCreditRequest(CreditRequest creditRequest, String channel) {
        log.info("Credit request received customerId={} amount={} durationMonths={} type={} channel={}",
                creditRequest.getCustomerId(), creditRequest.getAmount(),
                creditRequest.getDurationMonths(), creditRequest.getType(), channel);
        creditRequest.setId(UUID.randomUUID().toString());
        creditRequest.setStatus(CreditStatus.PENDING);
        creditRequest.setCreatedAt(LocalDateTime.now());
        creditRequest.setDecisionAt(null);
        creditRequest.setDecisionComment(null);
        CreditRequest saved = creditRequestRepository.saveAndFlush(creditRequest);
        log.info("Credit request saved id={} customerId={} status={}",
                saved.getId(), saved.getCustomerId(), saved.getStatus());
        eventPublisher.publishEvent(new CreditDomainEvent(
                creditCreatedTopic,
                CreditEvent.created(saved, channel)
        ));
        return saved;
    }

    @Transactional
    public CreditRequest acceptCreditRequest(String id, String comment) {
        return process(id, CreditStatus.ACCEPTED, comment);
    }

    @Transactional
    public CreditRequest rejectCreditRequest(String id, String comment) {
        return process(id, CreditStatus.REJECTED, comment);
    }

    private CreditRequest process(String id, CreditStatus decision, String comment) {
        CreditRequest creditRequest = getCreditRequestById(id);
        if (creditRequest.getStatus() != CreditStatus.PENDING) {
            throw new CreditRequestAlreadyProcessedException(id, creditRequest.getStatus());
        }
        creditRequest.setStatus(decision);
        creditRequest.setDecisionAt(LocalDateTime.now());
        creditRequest.setDecisionComment(comment == null || comment.isBlank() ? null : comment.trim());
        CreditRequest saved = creditRequestRepository.saveAndFlush(creditRequest);
        log.info("Credit request processed id={} customerId={} status={}",
                saved.getId(), saved.getCustomerId(), saved.getStatus());
        eventPublisher.publishEvent(new CreditDomainEvent(
                creditDecisionTopic,
                CreditEvent.decided(saved)
        ));
        return saved;
    }
}
