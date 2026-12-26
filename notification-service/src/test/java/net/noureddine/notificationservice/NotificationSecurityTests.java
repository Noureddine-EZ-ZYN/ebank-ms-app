package net.noureddine.notificationservice;

import net.noureddine.notificationservice.entities.Notification;
import net.noureddine.notificationservice.repository.NotificationRepository;
import net.noureddine.notificationservice.service.NotificationService;
import net.noureddine.notificationservice.support.TestJwtConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "spring.kafka.listener.auto-startup=false"
})
@AutoConfigureMockMvc
@Import(TestJwtConfig.class)
class NotificationSecurityTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NotificationRepository notificationRepository;

    @BeforeEach
    void seed() {
        notificationRepository.deleteAll();
        LocalDateTime now = LocalDateTime.now();

        notificationRepository.save(Notification.builder()
                .id("notif-advisor-1")
                .eventId("evt-advisor-1")
                .creditRequestId("req-advisor-1")
                .customerId(1L)
                .audience(NotificationService.AUDIENCE_ADVISOR)
                .eventType("CREDIT_CREATED")
                .decisionStatus("PENDING")
                .amount(new BigDecimal("15000.00"))
                .durationMonths(24)
                .creditType("PERSONAL")
                .title("Nouvelle demande de crédit")
                .message("Le client #1 a soumis une demande")
                .createdAt(now.minusMinutes(3))
                .read(false)
                .build());

        notificationRepository.save(Notification.builder()
                .id("notif-advisor-2")
                .eventId("evt-advisor-2")
                .creditRequestId("req-advisor-2")
                .customerId(2L)
                .audience(NotificationService.AUDIENCE_ADVISOR)
                .eventType("CREDIT_CREATED")
                .decisionStatus("PENDING")
                .amount(new BigDecimal("10000.00"))
                .durationMonths(12)
                .creditType("PERSONAL")
                .title("Nouvelle demande de crédit")
                .message("Le client #2 a soumis une demande")
                .createdAt(now.minusMinutes(2))
                .read(false)
                .build());

        notificationRepository.save(Notification.builder()
                .id("notif-client-1")
                .eventId("evt-client-1")
                .creditRequestId("req-client-1")
                .customerId(1L)
                .audience(NotificationService.AUDIENCE_CLIENT)
                .eventType("CREDIT_ACCEPTED")
                .decisionStatus("ACCEPTED")
                .amount(new BigDecimal("15000.00"))
                .durationMonths(24)
                .creditType("PERSONAL")
                .title("Demande de crédit acceptée")
                .message("Message décision client 1")
                .createdAt(now.minusMinutes(1))
                .read(false)
                .build());

        notificationRepository.save(Notification.builder()
                .id("notif-client-2")
                .eventId("evt-client-2")
                .creditRequestId("req-client-2")
                .customerId(2L)
                .audience(NotificationService.AUDIENCE_CLIENT)
                .eventType("CREDIT_REJECTED")
                .decisionStatus("REJECTED")
                .amount(new BigDecimal("10000.00"))
                .durationMonths(12)
                .creditType("PERSONAL")
                .title("Demande de crédit refusée")
                .message("Message décision client 2")
                .createdAt(now)
                .read(false)
                .build());
    }

    @Test
    void unauthenticatedRequestsAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/notifications/customer/1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/notifications"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clientOnlySeesOwnDecisionNotifications() throws Exception {
        // Mohammed (client 1) ne voit que la décision le concernant, pas la création.
        mockMvc.perform(get("/notifications/customer/1").with(clientJwt(1L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value("notif-client-1"))
                .andExpect(jsonPath("$[0].audience").value("CLIENT"));

        mockMvc.perform(get("/notifications/customer/2").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/notifications/customer/1/unread-count").with(clientJwt(1L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        mockMvc.perform(get("/notifications").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/notifications/read-all").with(clientJwt(1L)))
                .andExpect(status().isForbidden());
    }

    @Test
    void clientCannotMarkAdvisorOrOtherCustomerNotificationsAsRead() throws Exception {
        // Même pour son propre customerId, la création est réservée au conseiller.
        mockMvc.perform(put("/notifications/notif-advisor-1/read").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/notifications/notif-client-2/read").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/notifications/customer/2/read-all").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/notifications/customer/1/read-all").with(clientJwt(1L)))
                .andExpect(status().isNoContent());

        assertTrue(notificationRepository.findById("notif-client-1").orElseThrow().isRead());
        assertFalse(notificationRepository.findById("notif-advisor-1").orElseThrow().isRead());
    }

    @Test
    void advisorOnlySeesCreationNotificationsAndCanMarkThemAsRead() throws Exception {
        mockMvc.perform(get("/notifications").with(advisorJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].id",
                        containsInAnyOrder("notif-advisor-1", "notif-advisor-2")));

        mockMvc.perform(get("/notifications/customer/1").with(advisorJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value("notif-advisor-1"));

        mockMvc.perform(get("/notifications/customer/1/unread-count").with(advisorJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        // Une décision destinée au client n'apparaît pas dans la boîte du conseiller.
        mockMvc.perform(put("/notifications/notif-client-1/read").with(advisorJwt()))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/notifications/notif-advisor-1/read").with(advisorJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));

        mockMvc.perform(put("/notifications/read-all").with(advisorJwt()))
                .andExpect(status().isNoContent());

        assertTrue(notificationRepository.findById("notif-advisor-2").orElseThrow().isRead());
        assertFalse(notificationRepository.findById("notif-client-1").orElseThrow().isRead());
    }

    @Test
    void botTechnicalTokenCannotAccessNotifications() throws Exception {
        mockMvc.perform(get("/notifications/customer/1").with(botJwt()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/notifications").with(botJwt()))
                .andExpect(status().isForbidden());
    }

    private static JwtRequestPostProcessor clientJwt(long customerId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))
                .jwt(token -> token
                        .claim("preferred_username", "client" + customerId)
                        .claim("customer_id", customerId)
                        .claim("realm_access", Map.of("roles", List.of("CLIENT"))));
    }

    private static JwtRequestPostProcessor advisorJwt() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CONSEILLER"))
                .jwt(token -> token
                        .claim("preferred_username", "conseiller")
                        .claim("realm_access", Map.of("roles", List.of("CONSEILLER"))));
    }

    private static JwtRequestPostProcessor botJwt() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_BOT"))
                .jwt(token -> token
                        .claim("preferred_username", "service-account-ebank-bot")
                        .claim("realm_access", Map.of("roles", List.of("BOT"))));
    }
}
