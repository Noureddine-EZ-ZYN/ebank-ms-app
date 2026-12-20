package net.noureddine.customerservice.dto;

public record VerifyTelegramLinkRequest(
        String code,
        Long telegramChatId,
        String telegramUsername,
        String telegramDisplayName
) {
}
