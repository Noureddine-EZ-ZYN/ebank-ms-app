package net.noureddine.creditservice;

import net.noureddine.creditservice.entities.CreditRequest;
import net.noureddine.creditservice.entities.CreditStatus;
import net.noureddine.creditservice.service.CreditService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(properties = {
        "spring.cloud.discovery.enabled=false",
        "eureka.client.enabled=false"
})
class CreditServiceApplicationTests {

    @Autowired
    private CreditService creditService;

    @Test
    void contextLoads() {
    }

    @Test
    void submitCreditRequestRequiresConfirmationAndReturnsReference() {
        assertThrows(IllegalArgumentException.class, () ->
                creditService.submitCreditRequest(1L, new BigDecimal("12000.00"), 24, "PERSONAL", false));

        CreditRequest created = creditService.submitCreditRequest(
                1L, new BigDecimal("12000.00"), 24, "auto", true);

        assertNotNull(created.getId());
        assertEquals(1L, created.getCustomerId());
        assertEquals(CreditStatus.PENDING, created.getStatus());
        assertEquals("AUTO", created.getType());
        assertEquals(24, created.getDurationMonths());
    }
}
