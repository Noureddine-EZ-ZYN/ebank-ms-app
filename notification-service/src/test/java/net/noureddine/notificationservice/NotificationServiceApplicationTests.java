package net.noureddine.notificationservice;

import net.noureddine.notificationservice.controllers.NotificationRestController;
import net.noureddine.notificationservice.entities.Notification;
import net.noureddine.notificationservice.events.CreditDecisionEvent;
import net.noureddine.notificationservice.repository.NotificationRepository;
import net.noureddine.notificationservice.service.NotificationService;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.cloud.discovery.enabled=false",
        "eureka.client.enabled=false",
        "spring.kafka.consumer.auto-offset-reset=earliest"
})
@EmbeddedKafka(
        partitions = 1,
        topics = {"credit-created-events", "credit-decision-events"},
        bootstrapServersProperty = "spring.kafka.bootstrap-servers"
)
class NotificationServiceApplicationTests {

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private NotificationRestController notificationRestController;

    @Autowired
    private JsonMapper jsonMapper;

    @BeforeEach
    void cleanDb() {
        notificationRepository.deleteAll();
    }

    @Test
    void consumesCreationAndDecisionEventsFromKafkaAndDeduplicates() throws Exception {
        Map<String, Object> producerProps = KafkaTestUtils.producerProps(embeddedKafkaBroker);
        producerProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        producerProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        KafkaTemplate<String, String> template = new KafkaTemplate<>(
                new DefaultKafkaProducerFactory<>(producerProps));

        String requestId = UUID.randomUUID().toString();
        String createdEventId = UUID.randomUUID().toString();
        CreditDecisionEvent createdEvent = new CreditDecisionEvent(
                createdEventId,
                "CREDIT_CREATED",
                LocalDateTime.now().minusMinutes(5),
                requestId,
                1L,
                new BigDecimal("15000.00"),
                24,
                "PERSONAL",
                "PENDING",
                "TELEGRAM",
                LocalDateTime.now().minusMinutes(5),
                null,
                null
        );

        String decisionEventId = UUID.randomUUID().toString();
        CreditDecisionEvent decisionEvent = new CreditDecisionEvent(
                decisionEventId,
                "CREDIT_ACCEPTED",
                LocalDateTime.now(),
                requestId,
                1L,
                new BigDecimal("15000.00"),
                24,
                "PERSONAL",
                "ACCEPTED",
                null,
                LocalDateTime.now().minusMinutes(5),
                LocalDateTime.now(),
                "Dossier approuvé"
        );

        String createdPayload = jsonMapper.writeValueAsString(createdEvent);
        String decisionPayload = jsonMapper.writeValueAsString(decisionEvent);

        // Publish creation event + decision event (sent 3 times to test idempotency)
        template.send("credit-created-events", requestId, createdPayload).get();
        template.send("credit-decision-events", requestId, decisionPayload).get();
        template.send("credit-decision-events", requestId, decisionPayload).get();
        template.send("credit-decision-events", requestId, decisionPayload).get();

        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline && notificationRepository.count() < 2) {
            Thread.sleep(200);
        }
        Thread.sleep(800);

        List<Notification> saved = notificationRestController.getNotificationsForCustomer(1L);
        assertEquals(2, saved.size());
        assertEquals(2L, notificationRepository.count());

        assertTrue(saved.stream().anyMatch(n ->
                createdEventId.equals(n.getEventId())
                        && "PENDING".equals(n.getDecisionStatus())
                        && "TELEGRAM".equals(n.getChannel())
                        && "Demande de crédit créée".equals(n.getTitle())));

        Notification decisionNotification = saved.stream()
                .filter(n -> decisionEventId.equals(n.getEventId()))
                .findFirst()
                .orElseThrow();
        assertEquals(requestId, decisionNotification.getCreditRequestId());
        assertEquals("ACCEPTED", decisionNotification.getDecisionStatus());
        assertFalse(decisionNotification.isRead());
        assertTrue(decisionNotification.getMessage().contains(requestId));
        assertTrue(decisionNotification.getMessage().contains("Dossier approuvé"));
        assertEquals(2L, notificationRestController.getUnreadCount(1L).get("unreadCount"));

        // Direct duplicate invocation is also idempotent and marks read cleanly
        notificationService.handleCreditEvent(decisionEvent);
        assertEquals(2L, notificationRepository.count());

        Notification markedRead = notificationRestController.markAsRead(decisionNotification.getId());
        assertTrue(markedRead.isRead());
        assertEquals(1L, notificationRestController.getUnreadCount(1L).get("unreadCount"));
    }

    @Test
    void handlesRejectedDecisionAndSkipsSystemSeedEvents() {
        CreditDecisionEvent systemSeed = new CreditDecisionEvent(
                UUID.randomUUID().toString(),
                "CREDIT_CREATED",
                LocalDateTime.now(),
                UUID.randomUUID().toString(),
                2L,
                new BigDecimal("10000.00"),
                12,
                "PERSONAL",
                "PENDING",
                "SYSTEM",
                LocalDateTime.now(),
                null,
                null
        );
        assertTrue(notificationService.handleCreditEvent(systemSeed).isEmpty());
        assertEquals(0L, notificationRepository.count());

        CreditDecisionEvent angularCreated = new CreditDecisionEvent(
                UUID.randomUUID().toString(),
                "CREDIT_CREATED",
                LocalDateTime.now(),
                UUID.randomUUID().toString(),
                2L,
                new BigDecimal("25000.00"),
                36,
                "AUTO",
                "PENDING",
                "ANGULAR",
                LocalDateTime.now(),
                null,
                null
        );
        assertTrue(notificationService.handleCreditEvent(angularCreated).isPresent());
        assertTrue(notificationService.handleCreditEvent(angularCreated).isPresent());

        String rejectEventId = UUID.randomUUID().toString();
        String rejectRequestId = UUID.randomUUID().toString();
        CreditDecisionEvent rejected = new CreditDecisionEvent(
                rejectEventId,
                "CREDIT_REJECTED",
                LocalDateTime.now(),
                rejectRequestId,
                2L,
                new BigDecimal("25000.00"),
                36,
                "AUTO",
                "REJECTED",
                null,
                LocalDateTime.now().minusHours(1),
                LocalDateTime.now(),
                "Revenu insuffisant"
        );
        assertTrue(notificationService.handleCreditEvent(rejected).isPresent());
        assertTrue(notificationService.handleCreditEvent(rejected).isPresent());
        assertEquals(2L, notificationRepository.count());
        assertTrue(notificationRestController.getNotificationsForCustomer(2L).stream()
                .anyMatch(n -> "Demande de crédit refusée".equals(n.getTitle())));
    }
}
