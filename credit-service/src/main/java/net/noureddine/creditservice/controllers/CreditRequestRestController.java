package net.noureddine.creditservice.controllers;

import jakarta.validation.Valid;
import net.noureddine.creditservice.dto.CreditDecisionRequest;
import net.noureddine.creditservice.entities.CreditRequest;
import net.noureddine.creditservice.entities.CreditStatus;
import net.noureddine.creditservice.security.JwtCustomerClaims;
import net.noureddine.creditservice.service.CreditService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/credits")
public class CreditRequestRestController {
    private final CreditService creditService;

    public CreditRequestRestController(CreditService creditService) {
        this.creditService = creditService;
    }

    @GetMapping
    @PreAuthorize("hasRole('CONSEILLER')")
    public List<CreditRequest> getAllCreditRequests(@RequestParam(required = false) CreditStatus status) {
        return creditService.getAllCreditRequests(status);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public CreditRequest getCreditRequestById(@PathVariable String id,
                                              @AuthenticationPrincipal Jwt jwt) {
        CreditRequest creditRequest = creditService.getCreditRequestById(id);
        ensureCanAccess(creditRequest, jwt);
        return creditRequest;
    }

    @GetMapping("/customer/{customerId}")
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER')")
    public List<CreditRequest> getCreditRequestsByCustomer(@PathVariable Long customerId,
                                                           @AuthenticationPrincipal Jwt jwt) {
        if (!JwtCustomerClaims.hasRealmRole(jwt, JwtCustomerClaims.ROLE_ADVISOR)
                && !customerId.equals(JwtCustomerClaims.requireCustomerId(jwt))) {
            throw new AccessDeniedException(
                    "Vous ne pouvez consulter que vos propres demandes de credit.");
        }
        return creditService.getCreditRequestsByCustomer(customerId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CLIENT')")
    public CreditRequest createCreditRequest(
            @Valid @RequestBody CreditRequest creditRequest,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-Source-Channel", defaultValue = "ANGULAR") String channel) {
        Long authenticatedCustomerId = JwtCustomerClaims.requireCustomerId(jwt);
        if (creditRequest.getCustomerId() != null
                && !authenticatedCustomerId.equals(creditRequest.getCustomerId())) {
            throw new AccessDeniedException(
                    "Vous ne pouvez deposer une demande de credit que pour votre propre compte.");
        }
        creditRequest.setCustomerId(authenticatedCustomerId);
        return creditService.createCreditRequest(creditRequest, channel);
    }

    @PutMapping("/{id}/accept")
    @PreAuthorize("hasRole('CONSEILLER')")
    public CreditRequest acceptCreditRequest(@PathVariable String id,
                                             @RequestBody(required = false) CreditDecisionRequest decision) {
        return creditService.acceptCreditRequest(id, decision == null ? null : decision.comment());
    }

    @PutMapping("/{id}/reject")
    @PreAuthorize("hasRole('CONSEILLER')")
    public CreditRequest rejectCreditRequest(@PathVariable String id,
                                             @RequestBody(required = false) CreditDecisionRequest decision) {
        return creditService.rejectCreditRequest(id, decision == null ? null : decision.comment());
    }

    private void ensureCanAccess(CreditRequest creditRequest, Jwt jwt) {
        if (JwtCustomerClaims.hasRealmRole(jwt, JwtCustomerClaims.ROLE_ADVISOR)) {
            return;
        }
        Long authenticatedCustomerId = JwtCustomerClaims.requireCustomerId(jwt);
        if (!authenticatedCustomerId.equals(creditRequest.getCustomerId())) {
            throw new AccessDeniedException(
                    "Vous ne pouvez consulter que vos propres demandes de credit.");
        }
    }
}
