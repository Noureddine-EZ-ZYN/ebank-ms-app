package net.noureddine.notificationservice.events;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CreditDecisionEvent(
        String eventId,
        String eventType,
        LocalDateTime occurredAt,
        String requestId,
        Long customerId,
        BigDecimal amount,
        Integer durationMonths,
        String creditType,
        String status,
        String channel,
        LocalDateTime createdAt,
        LocalDateTime decisionAt,
        String decisionComment
) {
}
