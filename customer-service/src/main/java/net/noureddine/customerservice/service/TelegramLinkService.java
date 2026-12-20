package net.noureddine.customerservice.service;

import net.noureddine.customerservice.dto.DirectTelegramLinkRequest;
import net.noureddine.customerservice.dto.TelegramLinkResponse;
import net.noureddine.customerservice.dto.VerifyTelegramLinkRequest;
import net.noureddine.customerservice.entities.Customer;
import net.noureddine.customerservice.entities.TelegramLink;
import net.noureddine.customerservice.repository.CustomerRepository;
import net.noureddine.customerservice.repository.TelegramLinkRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Locale;

@Service
public class TelegramLinkService {
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_EXPIRY_MINUTES = 10;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TelegramLinkRepository telegramLinkRepository;
    private final CustomerRepository customerRepository;

    public TelegramLinkService(TelegramLinkRepository telegramLinkRepository,
                               CustomerRepository customerRepository) {
        this.telegramLinkRepository = telegramLinkRepository;
        this.customerRepository = customerRepository;
    }

    public TelegramLinkResponse getLinkStatusForCustomer(Long customerId) {
        Customer customer = requireCustomer(customerId);
        return telegramLinkRepository.findByCustomerId(customerId)
                .map(link -> toResponse(customer, link))
                .orElseGet(() -> unlinkedResponse(customer));
    }

    @Transactional
    public TelegramLinkResponse generateLinkCode(Long customerId) {
        if (customerId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "customerId is required");
        }
        Customer customer = requireCustomer(customerId);

        TelegramLink link = telegramLinkRepository.findByCustomerId(customerId)
                .orElseGet(() -> TelegramLink.builder().customerId(customerId).build());

        link.setLinkCode(generateUniqueCode());
        link.setCodeExpiresAt(LocalDateTime.now().plusMinutes(CODE_EXPIRY_MINUTES));
        link.setVerified(false);
        link.setTelegramChatId(null);
        link.setTelegramUsername(null);
        link.setTelegramDisplayName(null);
        link.setLinkedAt(null);

        TelegramLink saved = telegramLinkRepository.save(link);
        return toResponse(customer, saved);
    }

    @Transactional
    public TelegramLinkResponse verifyLinkCode(VerifyTelegramLinkRequest request) {
        if (request == null || request.code() == null || request.code().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le code d'association est obligatoire");
        }
        if (request.telegramChatId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "telegramChatId est obligatoire");
        }

        String normalizedCode = request.code().trim().toUpperCase(Locale.ROOT);
        TelegramLink link = telegramLinkRepository.findByLinkCodeIgnoreCase(normalizedCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Code d'association invalide"));

        if (link.getCodeExpiresAt() == null || link.getCodeExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.GONE, "Code d'association expiré. Générez un nouveau code dans Angular.");
        }

        releaseChatIdFromOtherCustomer(request.telegramChatId(), link.getCustomerId());

        link.setTelegramChatId(request.telegramChatId());
        link.setTelegramUsername(cleanOptional(request.telegramUsername()));
        link.setTelegramDisplayName(cleanOptional(request.telegramDisplayName()));
        link.setVerified(true);
        link.setLinkedAt(LocalDateTime.now());
        link.setLinkCode(null);
        link.setCodeExpiresAt(null);

        TelegramLink saved = telegramLinkRepository.save(link);
        Customer customer = requireCustomer(saved.getCustomerId());
        return toResponse(customer, saved);
    }

    @Transactional
    public TelegramLinkResponse linkDirectly(DirectTelegramLinkRequest request) {
        if (request == null || request.customerId() == null || request.telegramChatId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "customerId et telegramChatId sont obligatoires");
        }
        if (request.telegramChatId() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "telegramChatId doit être positif");
        }

        Customer customer = requireCustomer(request.customerId());
        releaseChatIdFromOtherCustomer(request.telegramChatId(), request.customerId());

        TelegramLink link = telegramLinkRepository.findByCustomerId(request.customerId())
                .orElseGet(() -> TelegramLink.builder().customerId(request.customerId()).build());

        link.setTelegramChatId(request.telegramChatId());
        link.setTelegramUsername(cleanOptional(request.telegramUsername()));
        link.setTelegramDisplayName(customer.getName());
        link.setVerified(true);
        link.setLinkedAt(LocalDateTime.now());
        link.setLinkCode(null);
        link.setCodeExpiresAt(null);

        TelegramLink saved = telegramLinkRepository.save(link);
        return toResponse(customer, saved);
    }

    @Transactional
    public void unlinkCustomer(Long customerId) {
        requireCustomer(customerId);
        telegramLinkRepository.deleteByCustomerId(customerId);
    }

    @Transactional
    public void unlinkByChatId(Long telegramChatId) {
        telegramLinkRepository.findByTelegramChatIdAndVerifiedTrue(telegramChatId)
                .ifPresent(telegramLinkRepository::delete);
    }

    public TelegramLinkResponse findLinkedCustomerByChatId(Long telegramChatId) {
        TelegramLink link = telegramLinkRepository.findByTelegramChatIdAndVerifiedTrue(telegramChatId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Aucun profil E-Bank associé à ce compte Telegram"));
        Customer customer = requireCustomer(link.getCustomerId());
        return toResponse(customer, link);
    }

    private void releaseChatIdFromOtherCustomer(Long telegramChatId, Long targetCustomerId) {
        telegramLinkRepository.findByTelegramChatIdAndVerifiedTrue(telegramChatId)
                .filter(existing -> !existing.getCustomerId().equals(targetCustomerId))
                .ifPresent(existing -> {
                    existing.setTelegramChatId(null);
                    existing.setTelegramUsername(null);
                    existing.setTelegramDisplayName(null);
                    existing.setVerified(false);
                    existing.setLinkedAt(null);
                    telegramLinkRepository.saveAndFlush(existing);
                });
    }

    private Customer requireCustomer(Long customerId) {
        return customerRepository.findById(customerId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Client introuvable avec l'id " + customerId));
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder code = new StringBuilder("EBK-");
            for (int i = 0; i < 6; i++) {
                code.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            String candidate = code.toString();
            if (telegramLinkRepository.findByLinkCodeIgnoreCase(candidate).isEmpty()) {
                return candidate;
            }
        }
        throw new IllegalStateException("Impossible de générer un code d'association unique");
    }

    private String cleanOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private TelegramLinkResponse unlinkedResponse(Customer customer) {
        return new TelegramLinkResponse(
                customer.getId(),
                customer.getName(),
                customer.getEmail(),
                false,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    private TelegramLinkResponse toResponse(Customer customer, TelegramLink link) {
        return new TelegramLinkResponse(
                customer.getId(),
                customer.getName(),
                customer.getEmail(),
                link.isVerified(),
                link.getTelegramChatId(),
                link.getTelegramUsername(),
                link.getTelegramDisplayName(),
                link.getLinkCode(),
                link.getCodeExpiresAt(),
                link.getLinkedAt()
        );
    }
}
