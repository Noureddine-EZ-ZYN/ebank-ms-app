package net.noureddine.customerservice.controllers;

import net.noureddine.customerservice.entities.Customer;
import net.noureddine.customerservice.security.JwtCustomerClaims;
import net.noureddine.customerservice.service.CustomerService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class CustomerRestController {
    private CustomerService customerService;

    public CustomerRestController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping("/customers")
    @PreAuthorize("hasRole('CONSEILLER')")
    public List<Customer> getAllCustomers() {
        return customerService.getAllCustomers();
    }

    @GetMapping("/customers/{id}")
    @PreAuthorize("hasAnyRole('CLIENT', 'CONSEILLER', 'BOT')")
    public Customer findCustomerById(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        JwtCustomerClaims.ensureOwnerAdvisorOrBot(jwt, id);
        return customerService.findCustomerById(id);
    }

    @PostMapping("/customer")
    @PreAuthorize("hasRole('CONSEILLER')")
    public Customer saveCustomer(@RequestBody Customer customer) {
        return customerService.saveCustomer(customer);
    }
}
