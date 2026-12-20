package net.noureddine.customerservice.controllers;

import net.noureddine.customerservice.dto.DirectTelegramLinkRequest;
import net.noureddine.customerservice.dto.GenerateTelegramCodeRequest;
import net.noureddine.customerservice.dto.TelegramLinkResponse;
import net.noureddine.customerservice.dto.VerifyTelegramLinkRequest;
import net.noureddine.customerservice.service.TelegramLinkService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/telegram-links")
public class TelegramLinkRestController {
    private final TelegramLinkService telegramLinkService;

    public TelegramLinkRestController(TelegramLinkService telegramLinkService) {
        this.telegramLinkService = telegramLinkService;
    }

    @GetMapping("/customer/{customerId}")
    public TelegramLinkResponse getLinkStatusForCustomer(@PathVariable Long customerId) {
        return telegramLinkService.getLinkStatusForCustomer(customerId);
    }

    @PostMapping("/code")
    public TelegramLinkResponse generateLinkCode(@RequestBody GenerateTelegramCodeRequest request) {
        return telegramLinkService.generateLinkCode(request == null ? null : request.customerId());
    }

    @PostMapping("/verify")
    public TelegramLinkResponse verifyLinkCode(@RequestBody VerifyTelegramLinkRequest request) {
        return telegramLinkService.verifyLinkCode(request);
    }

    @PostMapping("/direct")
    public TelegramLinkResponse linkDirectly(@RequestBody DirectTelegramLinkRequest request) {
        return telegramLinkService.linkDirectly(request);
    }

    @DeleteMapping("/customer/{customerId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlinkCustomer(@PathVariable Long customerId) {
        telegramLinkService.unlinkCustomer(customerId);
    }

    @DeleteMapping("/by-chat/{telegramChatId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlinkByChatId(@PathVariable Long telegramChatId) {
        telegramLinkService.unlinkByChatId(telegramChatId);
    }

    @GetMapping("/by-chat/{telegramChatId}")
    public TelegramLinkResponse findLinkedCustomerByChatId(@PathVariable Long telegramChatId) {
        return telegramLinkService.findLinkedCustomerByChatId(telegramChatId);
    }
}
