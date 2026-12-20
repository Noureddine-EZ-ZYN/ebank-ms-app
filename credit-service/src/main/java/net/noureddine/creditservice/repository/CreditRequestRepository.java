package net.noureddine.creditservice.repository;

import net.noureddine.creditservice.entities.CreditRequest;
import net.noureddine.creditservice.entities.CreditStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CreditRequestRepository extends JpaRepository<CreditRequest, String> {
    List<CreditRequest> findByCustomerIdOrderByCreatedAtDesc(Long customerId);

    List<CreditRequest> findByStatus(CreditStatus status);
}
