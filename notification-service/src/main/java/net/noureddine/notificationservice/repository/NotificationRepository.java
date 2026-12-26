package net.noureddine.notificationservice.repository;

import net.noureddine.notificationservice.entities.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, String> {
    boolean existsByEventId(String eventId);

    Optional<Notification> findByEventId(String eventId);

    List<Notification> findByCustomerIdAndAudienceOrderByCreatedAtDesc(Long customerId, String audience);

    List<Notification> findByAudienceOrderByCreatedAtDesc(String audience);

    long countByCustomerIdAndAudienceAndReadFalse(Long customerId, String audience);
}
