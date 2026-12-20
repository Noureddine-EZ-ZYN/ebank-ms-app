package net.noureddine.ebankbot.controllers;

import net.noureddine.ebankbot.telegram.TelegramBot;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/telegram")
public class TelegramBotController {
    private final TelegramBot telegramBot;

    public TelegramBotController(TelegramBot telegramBot) {
        this.telegramBot = telegramBot;
    }

    @GetMapping("/bot-info")
    public Map<String, Object> getBotInfo() {
        return Map.of(
                "configured", telegramBot.isRegistered(),
                "botUsername", telegramBot.getResolvedBotUsername()
        );
    }
}
