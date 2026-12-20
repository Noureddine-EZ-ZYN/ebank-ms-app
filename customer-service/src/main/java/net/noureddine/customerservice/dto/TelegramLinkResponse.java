package net.noureddine.customerservice.dto;

import java.time.LocalDateTime;

public record TelegramLinkResponse(
        Long customerId,
        String customerName,
        String customerEmail,
        boolean linked,
        Long telegramChatId,
        String telegramUsername,
        String telegramDisplayName,
        String linkCode,
        LocalDateTime codeExpiresAt,
        LocalDateTime linkedAt
) {
}
