package net.noureddine.notificationservice.controllers;

import net.noureddine.notificationservice.entities.Notification;
import net.noureddine.notificationservice.service.NotificationService;
import org.springframework.http.HttpStatus;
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
    public List<Notification> getNotifications(@RequestParam(required = false) Long customerId) {
        return customerId == null
                ? notificationService.getAllNotifications()
                : notificationService.getNotificationsForCustomer(customerId);
    }

    @GetMapping("/customer/{customerId}")
    public List<Notification> getNotificationsForCustomer(@PathVariable Long customerId) {
        return notificationService.getNotificationsForCustomer(customerId);
    }

    @GetMapping("/customer/{customerId}/unread-count")
    public Map<String, Long> getUnreadCount(@PathVariable Long customerId) {
        return Map.of("unreadCount", notificationService.getUnreadCount(customerId));
    }

    @PutMapping("/{id}/read")
    public Notification markAsRead(@PathVariable String id) {
        return notificationService.markAsRead(id);
    }

    @PutMapping("/customer/{customerId}/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllAsRead(@PathVariable Long customerId) {
        notificationService.markAllAsRead(customerId);
    }
}
