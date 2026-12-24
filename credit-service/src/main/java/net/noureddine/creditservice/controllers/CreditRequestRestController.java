package net.noureddine.creditservice.controllers;

import jakarta.validation.Valid;
import net.noureddine.creditservice.dto.CreditDecisionRequest;
import net.noureddine.creditservice.entities.CreditRequest;
import net.noureddine.creditservice.entities.CreditStatus;
import net.noureddine.creditservice.service.CreditService;
import org.springframework.http.HttpStatus;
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
    public List<CreditRequest> getAllCreditRequests(@RequestParam(required = false) CreditStatus status) {
        return creditService.getAllCreditRequests(status);
    }

    @GetMapping("/{id}")
    public CreditRequest getCreditRequestById(@PathVariable String id) {
        return creditService.getCreditRequestById(id);
    }

    @GetMapping("/customer/{customerId}")
    public List<CreditRequest> getCreditRequestsByCustomer(@PathVariable Long customerId) {
        return creditService.getCreditRequestsByCustomer(customerId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreditRequest createCreditRequest(
            @Valid @RequestBody CreditRequest creditRequest,
            @RequestHeader(value = "X-Source-Channel", defaultValue = "ANGULAR") String channel) {
        return creditService.createCreditRequest(creditRequest, channel);
    }

    @PutMapping("/{id}/accept")
    public CreditRequest acceptCreditRequest(@PathVariable String id,
                                             @RequestBody(required = false) CreditDecisionRequest decision) {
        return creditService.acceptCreditRequest(id, decision == null ? null : decision.comment());
    }

    @PutMapping("/{id}/reject")
    public CreditRequest rejectCreditRequest(@PathVariable String id,
                                             @RequestBody(required = false) CreditDecisionRequest decision) {
        return creditService.rejectCreditRequest(id, decision == null ? null : decision.comment());
    }
}
