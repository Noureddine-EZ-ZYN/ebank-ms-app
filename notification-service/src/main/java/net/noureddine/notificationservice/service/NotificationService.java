package net.noureddine.notificationservice.service;

import net.noureddine.notificationservice.entities.Notification;
import net.noureddine.notificationservice.events.CreditDecisionEvent;
import net.noureddine.notificationservice.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    /** Notification destinée au client : décision (acceptation ou refus) de sa demande. */
    public static final String AUDIENCE_CLIENT = "CLIENT";
    /** Notification destinée au conseiller : nouvelle demande de crédit créée. */
    public static final String AUDIENCE_ADVISOR = "CONSEILLER";

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    public Optional<Notification> handleDecisionEvent(CreditDecisionEvent event) {
        return handleCreditEvent(event);
    }

    public Optional<Notification> handleCreditEvent(CreditDecisionEvent event) {
        if (event == null || isBlank(event.eventId()) || isBlank(event.requestId()) || event.customerId() == null) {
            log.warn("Événement crédit ignoré (champs obligatoires manquants): {}", event);
            return Optional.empty();
        }

        if ("SYSTEM".equalsIgnoreCase(event.channel())) {
            log.debug("Événement d'initialisation SYSTEM ignoré (eventId={})", event.eventId());
            return Optional.empty();
        }

        String normalizedStatus = resolveStatus(event);
        if (normalizedStatus == null) {
            log.debug("Événement crédit avec statut non supporté ignoré (eventId={}, status={})",
                    event.eventId(), event.status());
            return Optional.empty();
        }

        if (notificationRepository.existsByEventId(event.eventId())) {
            log.info("Événement déjà traité (eventId={}), aucune notification dupliquée créée.", event.eventId());
            return notificationRepository.findByEventId(event.eventId());
        }

        String eventType = resolveEventType(event, normalizedStatus);
        String audience = resolveAudience(eventType, normalizedStatus);
        String title = buildTitle(normalizedStatus);
        String message = buildMessage(event, normalizedStatus);

        Notification notification = Notification.builder()
                .id(UUID.randomUUID().toString())
                .eventId(event.eventId())
                .creditRequestId(event.requestId())
                .customerId(event.customerId())
                .audience(audience)
                .eventType(eventType)
                .decisionStatus(normalizedStatus)
                .amount(event.amount())
                .durationMonths(event.durationMonths())
                .creditType(event.creditType())
                .channel(isBlank(event.channel()) ? null : event.channel().trim().toUpperCase(Locale.ROOT))
                .title(title)
                .message(message)
                .decisionComment(event.decisionComment())
                .decisionAt(event.decisionAt())
                .createdAt(LocalDateTime.now())
                .read(false)
                .build();

        try {
            Notification saved = notificationRepository.saveAndFlush(notification);
            log.info("Notification enregistrée (id={}, eventId={}, audience={}, type={}, requestId={}, customerId={})",
                    saved.getId(), saved.getEventId(), saved.getAudience(), saved.getEventType(),
                    saved.getCreditRequestId(), saved.getCustomerId());
            return Optional.of(saved);
        } catch (DataIntegrityViolationException duplicate) {
            log.info("Doublon intercepté en base pour eventId={}", event.eventId());
            return notificationRepository.findByEventId(event.eventId());
        }
    }

    public List<Notification> getClientNotifications(Long customerId) {
        return notificationRepository.findByCustomerIdAndAudienceOrderByCreatedAtDesc(
                customerId, AUDIENCE_CLIENT);
    }

    public List<Notification> getAdvisorNotifications() {
        return notificationRepository.findByAudienceOrderByCreatedAtDesc(AUDIENCE_ADVISOR);
    }

    public List<Notification> getAdvisorNotificationsForCustomer(Long customerId) {
        return notificationRepository.findByCustomerIdAndAudienceOrderByCreatedAtDesc(
                customerId, AUDIENCE_ADVISOR);
    }

    public long getClientUnreadCount(Long customerId) {
        return notificationRepository.countByCustomerIdAndAudienceAndReadFalse(
                customerId, AUDIENCE_CLIENT);
    }

    public long getAdvisorUnreadCountForCustomer(Long customerId) {
        return notificationRepository.countByCustomerIdAndAudienceAndReadFalse(
                customerId, AUDIENCE_ADVISOR);
    }

    public Notification getNotificationById(String id) {
        return notificationRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Notification introuvable: " + id));
    }

    @Transactional
    public Notification markAsRead(String id) {
        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Notification introuvable: " + id));
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(LocalDateTime.now());
            return notificationRepository.save(notification);
        }
        return notification;
    }

    @Transactional
    public void markAllAsRead(Long customerId, String audience) {
        List<Notification> notifications = notificationRepository
                .findByCustomerIdAndAudienceOrderByCreatedAtDesc(customerId, audience);
        markNotificationsAsRead(notifications);
    }

    @Transactional
    public void markAllAdvisorNotificationsAsRead() {
        List<Notification> notifications = notificationRepository
                .findByAudienceOrderByCreatedAtDesc(AUDIENCE_ADVISOR);
        markNotificationsAsRead(notifications);
    }

    private void markNotificationsAsRead(List<Notification> notifications) {
        LocalDateTime now = LocalDateTime.now();
        notifications.stream()
                .filter(n -> !n.isRead())
                .forEach(n -> {
                    n.setRead(true);
                    n.setReadAt(now);
                });
        notificationRepository.saveAll(notifications);
    }

    private String resolveStatus(CreditDecisionEvent event) {
        if ("CREDIT_CREATED".equalsIgnoreCase(event.eventType()) || "PENDING".equalsIgnoreCase(event.status())) {
            return "PENDING";
        }
        if ("ACCEPTED".equalsIgnoreCase(event.status()) || "CREDIT_ACCEPTED".equalsIgnoreCase(event.eventType())) {
            return "ACCEPTED";
        }
        if ("REJECTED".equalsIgnoreCase(event.status()) || "CREDIT_REJECTED".equalsIgnoreCase(event.eventType())) {
            return "REJECTED";
        }
        return null;
    }

    private String resolveEventType(CreditDecisionEvent event, String normalizedStatus) {
        if (!isBlank(event.eventType())) {
            return event.eventType().trim().toUpperCase(Locale.ROOT);
        }
        return switch (normalizedStatus) {
            case "PENDING" -> "CREDIT_CREATED";
            case "ACCEPTED" -> "CREDIT_ACCEPTED";
            case "REJECTED" -> "CREDIT_REJECTED";
            default -> normalizedStatus;
        };
    }

    private String resolveAudience(String eventType, String normalizedStatus) {
        if ("CREDIT_CREATED".equalsIgnoreCase(eventType) || "PENDING".equals(normalizedStatus)) {
            return AUDIENCE_ADVISOR;
        }
        return AUDIENCE_CLIENT;
    }

    private String buildTitle(String normalizedStatus) {
        return switch (normalizedStatus) {
            case "PENDING" -> "Nouvelle demande de crédit";
            case "ACCEPTED" -> "Demande de crédit acceptée";
            case "REJECTED" -> "Demande de crédit refusée";
            default -> "Mise à jour demande de crédit";
        };
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String buildMessage(CreditDecisionEvent event, String normalizedStatus) {
        String amountText = event.amount() != null
                ? event.amount().stripTrailingZeros().toPlainString() + " MAD"
                : "montant non précisé";
        String durationText = event.durationMonths() != null
                ? event.durationMonths() + " mois"
                : "durée non précisée";

        StringBuilder sb = new StringBuilder();
        if ("PENDING".equals(normalizedStatus)) {
            sb.append("Le client #")
                    .append(event.customerId())
                    .append(" a soumis la demande de crédit ")
                    .append(event.requestId())
                    .append(" (")
                    .append(amountText)
                    .append(" sur ")
                    .append(durationText)
                    .append(")");
            if (!isBlank(event.channel())) {
                sb.append(" via ").append(event.channel().trim().toUpperCase(Locale.ROOT));
            }
            sb.append(". Elle est en attente de traitement.");
            return sb.toString();
        }

        sb.append("Votre demande de crédit ")
                .append(event.requestId())
                .append(" (")
                .append(amountText)
                .append(" sur ")
                .append(durationText)
                .append(") a été ")
                .append("ACCEPTED".equals(normalizedStatus) ? "acceptée" : "refusée")
                .append(" par un conseiller.");
        if (!isBlank(event.decisionComment())) {
            sb.append(" Commentaire : ").append(event.decisionComment().trim());
        }
        return sb.toString();
    }
}
