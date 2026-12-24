package net.noureddine.creditservice;

import net.noureddine.creditservice.entities.CreditRequest;
import net.noureddine.creditservice.service.CreditService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.math.BigDecimal;

@SpringBootApplication
public class CreditServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CreditServiceApplication.class, args);
    }

    @Bean
    CommandLineRunner commandLineRunner(CreditService creditService) {
        return args -> {
            creditService.createCreditRequest(CreditRequest.builder()
                    .customerId(1L)
                    .amount(new BigDecimal("15000.00"))
                    .durationMonths(24)
                    .type("PERSONAL")
                    .build(), "SYSTEM");
            creditService.createCreditRequest(CreditRequest.builder()
                    .customerId(2L)
                    .amount(new BigDecimal("250000.00"))
                    .durationMonths(240)
                    .type("MORTGAGE")
                    .build(), "SYSTEM");
            creditService.createCreditRequest(CreditRequest.builder()
                    .customerId(3L)
                    .amount(new BigDecimal("8000.00"))
                    .durationMonths(12)
                    .type("AUTO")
                    .build(), "SYSTEM");
        };
    }
}
