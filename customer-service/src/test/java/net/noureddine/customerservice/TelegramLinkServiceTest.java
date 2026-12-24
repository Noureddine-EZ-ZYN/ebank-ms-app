package net.noureddine.customerservice;

import net.noureddine.customerservice.dto.DirectTelegramLinkRequest;
import net.noureddine.customerservice.dto.TelegramLinkResponse;
import net.noureddine.customerservice.dto.VerifyTelegramLinkRequest;
import net.noureddine.customerservice.service.TelegramLinkService;
import net.noureddine.customerservice.support.TestJwtConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.cloud.discovery.enabled=false",
        "eureka.client.enabled=false"
})
@Import(TestJwtConfig.class)
class TelegramLinkServiceTest {

    @Autowired
    private TelegramLinkService telegramLinkService;

    @Test
    void generateVerifyAndLookupTelegramLink() {
        TelegramLinkResponse generated = telegramLinkService.generateLinkCode(1L);
        assertFalse(generated.linked());
        assertNotNull(generated.linkCode());
        assertTrue(generated.linkCode().startsWith("EBK-"));

        TelegramLinkResponse verified = telegramLinkService.verifyLinkCode(
                new VerifyTelegramLinkRequest(generated.linkCode().toLowerCase(), 99887766L, "mohammed_tg", "Mohammed"));
        assertTrue(verified.linked());
        assertEquals(1L, verified.customerId());
        assertEquals(99887766L, verified.telegramChatId());
        assertEquals("mohammed_tg", verified.telegramUsername());

        TelegramLinkResponse lookup = telegramLinkService.findLinkedCustomerByChatId(99887766L);
        assertEquals(1L, lookup.customerId());
        assertEquals("Mohammed", lookup.customerName());

        telegramLinkService.unlinkCustomer(1L);
        assertThrows(ResponseStatusException.class,
                () -> telegramLinkService.findLinkedCustomerByChatId(99887766L));
    }

    @Test
    void directLinkReassignsChatIdCleanly() {
        telegramLinkService.linkDirectly(new DirectTelegramLinkRequest(1L, 55443322L, "user_one"));
        TelegramLinkResponse reassigned = telegramLinkService.linkDirectly(
                new DirectTelegramLinkRequest(2L, 55443322L, "imane_tg"));

        assertTrue(reassigned.linked());
        assertEquals(2L, reassigned.customerId());
        assertFalse(telegramLinkService.getLinkStatusForCustomer(1L).linked());
        assertEquals(2L, telegramLinkService.findLinkedCustomerByChatId(55443322L).customerId());

        telegramLinkService.unlinkCustomer(2L);
    }
}
