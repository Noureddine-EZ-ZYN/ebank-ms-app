package net.noureddine.notificationservice;

import net.noureddine.notificationservice.entities.Notification;
import net.noureddine.notificationservice.repository.NotificationRepository;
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
        notificationRepository.save(Notification.builder()
                .id("notif-customer-2")
                .eventId("evt-1")
                .creditRequestId("req-1")
                .customerId(2L)
                .eventType("CREDIT_CREATED")
                .decisionStatus("PENDING")
                .amount(new BigDecimal("10000.00"))
                .durationMonths(12)
                .creditType("PERSONAL")
                .title("Demande de credit creee")
                .message("Message")
                .createdAt(LocalDateTime.now())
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
    void clientCannotReadAnotherCustomerNotifications() throws Exception {
        mockMvc.perform(get("/notifications/customer/1").with(clientJwt(1L)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/notifications/customer/2").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/notifications/customer/2/unread-count").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/notifications").with(clientJwt(1L)))
                .andExpect(status().isForbidden());
    }

    @Test
    void clientCannotMarkAnotherCustomerNotificationsAsRead() throws Exception {
        mockMvc.perform(put("/notifications/notif-customer-2/read").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/notifications/customer/2/read-all").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/notifications/customer/1/read-all").with(clientJwt(1L)))
                .andExpect(status().isNoContent());
    }

    @Test
    void advisorCanReadAndProcessAnyCustomerNotifications() throws Exception {
        mockMvc.perform(get("/notifications").with(advisorJwt()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/notifications/customer/2").with(advisorJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("notif-customer-2"));

        mockMvc.perform(put("/notifications/notif-customer-2/read").with(advisorJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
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
}
