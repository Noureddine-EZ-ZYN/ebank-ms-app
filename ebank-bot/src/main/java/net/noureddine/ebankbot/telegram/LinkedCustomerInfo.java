package net.noureddine.ebankbot.telegram;

import java.time.LocalDateTime;

public record LinkedCustomerInfo(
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
