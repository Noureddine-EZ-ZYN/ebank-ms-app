package net.noureddine.customerservice.dto;

public record DirectTelegramLinkRequest(
        Long customerId,
        Long telegramChatId,
        String telegramUsername
) {
}
