package net.noureddine.ebankservice.controllers;


import net.noureddine.ebankservice.entities.BankAccount;
import net.noureddine.ebankservice.service.EbankService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class EbankRestController {
    private EbankService ebankService;

    public EbankRestController(EbankService ebankService) {
        this.ebankService = ebankService;
    }

    @GetMapping("/accounts")
    @PreAuthorize("hasRole('CONSEILLER')")
    public List<BankAccount> getAllBankAccounts() {
        return ebankService.getAllBankAccounts();
    }

    @GetMapping("/accounts/{id}")
    @PreAuthorize("hasRole('CONSEILLER')")
    public BankAccount getBankAccountById(@PathVariable String id) {
        return ebankService.getBankAccountById(id);
    }

    @PostMapping("/account")
    @PreAuthorize("hasRole('CONSEILLER')")
    public BankAccount save(@RequestBody BankAccount bankAccount) {
        return ebankService.save(bankAccount);
    }
}
