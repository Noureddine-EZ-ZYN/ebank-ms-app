package net.noureddine.customerservice.repository;

import net.noureddine.customerservice.entities.TelegramLink;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TelegramLinkRepository extends JpaRepository<TelegramLink, Long> {
    Optional<TelegramLink> findByCustomerId(Long customerId);

    Optional<TelegramLink> findByTelegramChatIdAndVerifiedTrue(Long telegramChatId);

    Optional<TelegramLink> findByLinkCodeIgnoreCase(String linkCode);

    void deleteByCustomerId(Long customerId);
}
