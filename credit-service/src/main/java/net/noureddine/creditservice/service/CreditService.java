package net.noureddine.creditservice.service;

import net.noureddine.creditservice.entities.CreditRequest;
import net.noureddine.creditservice.entities.CreditStatus;
import net.noureddine.creditservice.exceptions.CreditRequestAlreadyProcessedException;
import net.noureddine.creditservice.exceptions.CreditRequestNotFoundException;
import net.noureddine.creditservice.repository.CreditRequestRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class CreditService {
    private final CreditRequestRepository creditRequestRepository;

    public CreditService(CreditRequestRepository creditRequestRepository) {
        this.creditRequestRepository = creditRequestRepository;
    }

    public List<CreditRequest> getAllCreditRequests(CreditStatus status) {
        return status == null
                ? creditRequestRepository.findAll()
                : creditRequestRepository.findByStatus(status);
    }

    public CreditRequest getCreditRequestById(String id) {
        return creditRequestRepository.findById(id)
                .orElseThrow(() -> new CreditRequestNotFoundException(id));
    }

    public List<CreditRequest> getCreditRequestsByCustomer(Long customerId) {
        return creditRequestRepository.findByCustomerIdOrderByCreatedAtDesc(customerId);
    }

    public CreditRequest createCreditRequest(CreditRequest creditRequest) {
        creditRequest.setId(UUID.randomUUID().toString());
        creditRequest.setStatus(CreditStatus.PENDING);
        creditRequest.setCreatedAt(LocalDateTime.now());
        creditRequest.setDecisionAt(null);
        creditRequest.setDecisionComment(null);
        return creditRequestRepository.save(creditRequest);
    }

    public CreditRequest acceptCreditRequest(String id, String comment) {
        return process(id, CreditStatus.ACCEPTED, comment);
    }

    public CreditRequest rejectCreditRequest(String id, String comment) {
        return process(id, CreditStatus.REJECTED, comment);
    }

    private CreditRequest process(String id, CreditStatus decision, String comment) {
        CreditRequest creditRequest = getCreditRequestById(id);
        if (creditRequest.getStatus() != CreditStatus.PENDING) {
            throw new CreditRequestAlreadyProcessedException(id, creditRequest.getStatus());
        }
        creditRequest.setStatus(decision);
        creditRequest.setDecisionAt(LocalDateTime.now());
        creditRequest.setDecisionComment(comment == null || comment.isBlank() ? null : comment.trim());
        return creditRequestRepository.save(creditRequest);
    }
}
