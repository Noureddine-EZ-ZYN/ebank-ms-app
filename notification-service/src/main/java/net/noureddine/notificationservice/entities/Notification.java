package net.noureddine.notificationservice.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Notification {
    @Id
    private String id;

    @Column(nullable = false, unique = true)
    private String eventId;

    @Column(nullable = false)
    private String creditRequestId;

    @Column(nullable = false)
    private Long customerId;

    /**
     * Destinataire de la notification : CLIENT pour les décisions
     * (acceptation/refus), CONSEILLER pour les nouvelles demandes créées.
     */
    @Column(nullable = false, length = 20)
    private String audience;

    @Column(nullable = false)
    private String eventType;

    @Column(nullable = false)
    private String decisionStatus;

    @Column(precision = 15, scale = 2)
    private BigDecimal amount;

    private Integer durationMonths;

    private String creditType;

    @Column(length = 30)
    private String channel;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, length = 1000)
    private String message;

    @Column(length = 500)
    private String decisionComment;

    private LocalDateTime decisionAt;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "is_read", nullable = false)
    private boolean read;

    private LocalDateTime readAt;
}
