package net.noureddine.customerservice.controllers;

import net.noureddine.customerservice.dto.DirectTelegramLinkRequest;
import net.noureddine.customerservice.dto.GenerateTelegramCodeRequest;
import net.noureddine.customerservice.dto.TelegramLinkResponse;
import net.noureddine.customerservice.dto.VerifyTelegramLinkRequest;
import net.noureddine.customerservice.security.JwtCustomerClaims;
import net.noureddine.customerservice.service.TelegramLinkService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public TelegramLinkResponse getLinkStatusForCustomer(@PathVariable Long customerId,
                                                         @AuthenticationPrincipal Jwt jwt) {
        JwtCustomerClaims.ensureOwnerOrAdvisor(jwt, customerId);
        return telegramLinkService.getLinkStatusForCustomer(customerId);
    }

    @PostMapping("/code")
    @PreAuthorize("hasRole('CLIENT')")
    public TelegramLinkResponse generateLinkCode(@RequestBody(required = false) GenerateTelegramCodeRequest request,
                                                 @AuthenticationPrincipal Jwt jwt) {
        Long authenticatedCustomerId = JwtCustomerClaims.requireCustomerId(jwt);
        if (request != null && request.customerId() != null
                && !authenticatedCustomerId.equals(request.customerId())) {
            throw new AccessDeniedException(
                    "Vous ne pouvez generer un code de liaison que pour votre propre compte.");
        }
        return telegramLinkService.generateLinkCode(authenticatedCustomerId);
    }

    @PostMapping("/verify")
    @PreAuthorize("hasRole('BOT')")
    public TelegramLinkResponse verifyLinkCode(@RequestBody VerifyTelegramLinkRequest request) {
        return telegramLinkService.verifyLinkCode(request);
    }

    @PostMapping("/direct")
    @PreAuthorize("hasRole('CLIENT')")
    public TelegramLinkResponse linkDirectly(@RequestBody DirectTelegramLinkRequest request,
                                             @AuthenticationPrincipal Jwt jwt) {
        if (request == null) {
            throw new IllegalArgumentException("Le corps de la requete est obligatoire.");
        }
        Long authenticatedCustomerId = JwtCustomerClaims.requireCustomerId(jwt);
        if (request.customerId() != null && !authenticatedCustomerId.equals(request.customerId())) {
            throw new AccessDeniedException(
                    "Vous ne pouvez associer Telegram qu'a votre propre compte.");
        }
        return telegramLinkService.linkDirectly(new DirectTelegramLinkRequest(
                authenticatedCustomerId, request.telegramChatId(), request.telegramUsername()));
    }

    @DeleteMapping("/customer/{customerId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public void unlinkCustomer(@PathVariable Long customerId, @AuthenticationPrincipal Jwt jwt) {
        JwtCustomerClaims.ensureOwnerOrAdvisor(jwt, customerId);
        telegramLinkService.unlinkCustomer(customerId);
    }

    @DeleteMapping("/by-chat/{telegramChatId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('BOT')")
    public void unlinkByChatId(@PathVariable Long telegramChatId) {
        telegramLinkService.unlinkByChatId(telegramChatId);
    }

    @GetMapping("/by-chat/{telegramChatId}")
    @PreAuthorize("hasRole('BOT')")
    public TelegramLinkResponse findLinkedCustomerByChatId(@PathVariable Long telegramChatId) {
        return telegramLinkService.findLinkedCustomerByChatId(telegramChatId);
    }
}
