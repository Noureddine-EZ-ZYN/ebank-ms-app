package net.noureddine.notificationservice.controllers;

import net.noureddine.notificationservice.entities.Notification;
import net.noureddine.notificationservice.security.JwtCustomerClaims;
import net.noureddine.notificationservice.service.NotificationService;
import org.springframework.http.HttpStatus;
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

    @GetMapping
    @PreAuthorize("hasRole('CONSEILLER')")
    public List<Notification> getNotifications(@RequestParam(required = false) Long customerId,
                                                @AuthenticationPrincipal Jwt jwt) {
        if (customerId == null) {
            return notificationService.getAllNotifications();
        }
        JwtCustomerClaims.ensureOwnerOrAdvisor(jwt, customerId);
        return notificationService.getNotificationsForCustomer(customerId);
    }

    @GetMapping("/customer/{customerId}")
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public List<Notification> getNotificationsForCustomer(@PathVariable Long customerId,
                                                           @AuthenticationPrincipal Jwt jwt) {
        JwtCustomerClaims.ensureOwnerOrAdvisor(jwt, customerId);
        return notificationService.getNotificationsForCustomer(customerId);
    }

    @GetMapping("/customer/{customerId}/unread-count")
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public Map<String, Long> getUnreadCount(@PathVariable Long customerId,
                                            @AuthenticationPrincipal Jwt jwt) {
        JwtCustomerClaims.ensureOwnerOrAdvisor(jwt, customerId);
        return Map.of("unreadCount", notificationService.getUnreadCount(customerId));
    }

    @PutMapping("/{id}/read")
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public Notification markAsRead(@PathVariable String id,
                                   @AuthenticationPrincipal Jwt jwt) {
        Notification existing = notificationService.getNotificationById(id);
        JwtCustomerClaims.ensureOwnerOrAdvisor(jwt, existing.getCustomerId());
        return notificationService.markAsRead(id);
    }

    @PutMapping("/customer/{customerId}/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public void markAllAsRead(@PathVariable Long customerId,
                              @AuthenticationPrincipal Jwt jwt) {
        JwtCustomerClaims.ensureOwnerOrAdvisor(jwt, customerId);
        notificationService.markAllAsRead(customerId);
    }
}
