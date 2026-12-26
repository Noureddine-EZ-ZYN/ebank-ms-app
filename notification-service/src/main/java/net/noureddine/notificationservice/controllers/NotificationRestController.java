package net.noureddine.notificationservice.controllers;

import net.noureddine.notificationservice.entities.Notification;
import net.noureddine.notificationservice.security.JwtCustomerClaims;
import net.noureddine.notificationservice.service.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/notifications")
public class NotificationRestController {
    private final NotificationService notificationService;

    public NotificationRestController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /**
     * Boîte du conseiller : uniquement les notifications de nouvelles demandes
     * de crédit créées (audience CONSEILLER).
     */
    @GetMapping
    @PreAuthorize("hasRole('CONSEILLER')")
    public List<Notification> getNotifications(@RequestParam(required = false) Long customerId) {
        if (customerId == null) {
            return notificationService.getAdvisorNotifications();
        }
        return notificationService.getAdvisorNotificationsForCustomer(customerId);
    }

    @GetMapping("/customer/{customerId}")
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public List<Notification> getNotificationsForCustomer(@PathVariable Long customerId,
                                                           @AuthenticationPrincipal Jwt jwt) {
        JwtCustomerClaims.ensureOwnerOrAdvisor(jwt, customerId);
        if (JwtCustomerClaims.hasRealmRole(jwt, JwtCustomerClaims.ROLE_ADVISOR)) {
            return notificationService.getAdvisorNotificationsForCustomer(customerId);
        }
        return notificationService.getClientNotifications(customerId);
    }

    @GetMapping("/customer/{customerId}/unread-count")
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public Map<String, Long> getUnreadCount(@PathVariable Long customerId,
                                            @AuthenticationPrincipal Jwt jwt) {
        JwtCustomerClaims.ensureOwnerOrAdvisor(jwt, customerId);
        long count = JwtCustomerClaims.hasRealmRole(jwt, JwtCustomerClaims.ROLE_ADVISOR)
                ? notificationService.getAdvisorUnreadCountForCustomer(customerId)
                : notificationService.getClientUnreadCount(customerId);
        return Map.of("unreadCount", count);
    }

    @PutMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('CONSEILLER')")
    public void markAllAdvisorNotificationsAsRead() {
        notificationService.markAllAdvisorNotificationsAsRead();
    }

    @PutMapping("/{id}/read")
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public Notification markAsRead(@PathVariable String id,
                                   @AuthenticationPrincipal Jwt jwt) {
        Notification existing = notificationService.getNotificationById(id);
        ensureNotificationAccessible(jwt, existing);
        return notificationService.markAsRead(id);
    }

    @PutMapping("/customer/{customerId}/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public void markAllAsRead(@PathVariable Long customerId,
                              @AuthenticationPrincipal Jwt jwt) {
        JwtCustomerClaims.ensureOwnerOrAdvisor(jwt, customerId);
        String audience = JwtCustomerClaims.hasRealmRole(jwt, JwtCustomerClaims.ROLE_ADVISOR)
                ? NotificationService.AUDIENCE_ADVISOR
                : NotificationService.AUDIENCE_CLIENT;
        notificationService.markAllAsRead(customerId, audience);
    }

    private void ensureNotificationAccessible(Jwt jwt, Notification notification) {
        if (JwtCustomerClaims.hasRealmRole(jwt, JwtCustomerClaims.ROLE_ADVISOR)) {
            if (!NotificationService.AUDIENCE_ADVISOR.equals(notification.getAudience())) {
                throw new AccessDeniedException(
                        "Cette notification est destinée au client, pas au conseiller.");
            }
            return;
        }
        JwtCustomerClaims.ensureOwnerOrAdvisor(jwt, notification.getCustomerId());
        if (!NotificationService.AUDIENCE_CLIENT.equals(notification.getAudience())) {
            throw new AccessDeniedException(
                    "Cette notification est destinée au conseiller, pas au client.");
        }
    }
}
