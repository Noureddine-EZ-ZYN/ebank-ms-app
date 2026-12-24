package net.noureddine.creditservice.events;

import net.noureddine.creditservice.entities.CreditRequest;
import net.noureddine.creditservice.entities.CreditStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record CreditEvent(
        String eventId,
        CreditEventType eventType,
        LocalDateTime occurredAt,
        String requestId,
        Long customerId,
        BigDecimal amount,
        Integer durationMonths,
        String creditType,
        CreditStatus status,
        String channel,
        LocalDateTime createdAt,
        LocalDateTime decisionAt,
        String decisionComment
) {
    public static CreditEvent created(CreditRequest request, String channel) {
        return new CreditEvent(
                UUID.randomUUID().toString(),
                CreditEventType.CREDIT_CREATED,
                LocalDateTime.now(),
                request.getId(),
                request.getCustomerId(),
                request.getAmount(),
                request.getDurationMonths(),
                request.getType(),
                request.getStatus(),
                normalizeChannel(channel),
                request.getCreatedAt(),
                request.getDecisionAt(),
                request.getDecisionComment()
        );
    }

    public static CreditEvent decided(CreditRequest request) {
        CreditEventType type = request.getStatus() == CreditStatus.ACCEPTED
                ? CreditEventType.CREDIT_ACCEPTED
                : CreditEventType.CREDIT_REJECTED;
        return new CreditEvent(
                UUID.randomUUID().toString(),
                type,
                LocalDateTime.now(),
                request.getId(),
                request.getCustomerId(),
                request.getAmount(),
                request.getDurationMonths(),
                request.getType(),
                request.getStatus(),
                null,
                request.getCreatedAt(),
                request.getDecisionAt(),
                request.getDecisionComment()
        );
    }

    private static String normalizeChannel(String channel) {
        return (channel == null || channel.isBlank()) ? "ANGULAR" : channel.trim().toUpperCase();
    }
}
