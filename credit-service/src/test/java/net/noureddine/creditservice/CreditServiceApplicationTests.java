package net.noureddine.creditservice;

import net.noureddine.creditservice.entities.CreditRequest;
import net.noureddine.creditservice.entities.CreditStatus;
import net.noureddine.creditservice.events.CreditEvent;
import net.noureddine.creditservice.events.CreditEventType;
import net.noureddine.creditservice.exceptions.CreditRequestAlreadyProcessedException;
import net.noureddine.creditservice.service.CreditService;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.cloud.discovery.enabled=false",
        "eureka.client.enabled=false",
        "spring.kafka.admin.auto-create=false"
})
@EmbeddedKafka(
        partitions = 1,
        topics = {"credit-created-events", "credit-decision-events"},
        bootstrapServersProperty = "spring.kafka.bootstrap-servers"
)
class CreditServiceApplicationTests {

    @Autowired
    private CreditService creditService;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Consumer<String, String> createdConsumer;
    private Consumer<String, String> decisionConsumer;

    @BeforeEach
    void setUpConsumers() {
        createdConsumer = createConsumer("test-created-" + UUID.randomUUID(), "credit-created-events");
        decisionConsumer = createConsumer("test-decision-" + UUID.randomUUID(), "credit-decision-events");
    }

    @AfterEach
    void tearDownConsumers() {
        if (createdConsumer != null) {
            createdConsumer.close();
        }
        if (decisionConsumer != null) {
            decisionConsumer.close();
        }
    }

    @Test
    void contextLoads() {
    }

    @Test
    void submitCreditRequestRequiresConfirmationAndPublishesTelegramCreationEvent() {
        assertThrows(IllegalArgumentException.class, () ->
                creditService.submitCreditRequest(1L, new BigDecimal("12000.00"), 24, "PERSONAL", false));

        CreditRequest created = creditService.submitCreditRequest(
                1L, new BigDecimal("12000.00"), 24, "auto", true);

        assertNotNull(created.getId());
        assertEquals(1L, created.getCustomerId());
        assertEquals(CreditStatus.PENDING, created.getStatus());
        assertEquals("AUTO", created.getType());
        assertEquals(24, created.getDurationMonths());

        ConsumerRecord<String, String> record = awaitRecordByKey(createdConsumer, created.getId());
        CreditEvent event = jsonMapper.readValue(record.value(), CreditEvent.class);

        assertEquals(created.getId(), record.key());
        assertEquals(created.getId(), event.requestId());
        assertNotNull(event.eventId());
        assertEquals(CreditEventType.CREDIT_CREATED, event.eventType());
        assertEquals("TELEGRAM", event.channel());
        assertEquals(CreditStatus.PENDING, event.status());
    }

    @Test
    void angularCreationAndAdvisorDecisionPublishDistinctEventsWithRequestIdAsKey() {
        CreditRequest created = creditService.createCreditRequest(CreditRequest.builder()
                .customerId(2L)
                .amount(new BigDecimal("35000.00"))
                .durationMonths(36)
                .type("PERSONAL")
                .build(), "ANGULAR");

        ConsumerRecord<String, String> createdRecord = awaitRecordByKey(createdConsumer, created.getId());
        CreditEvent createdEvent = jsonMapper.readValue(createdRecord.value(), CreditEvent.class);
        assertEquals(created.getId(), createdRecord.key());
        assertEquals("ANGULAR", createdEvent.channel());
        assertEquals(CreditEventType.CREDIT_CREATED, createdEvent.eventType());

        CreditRequest accepted = creditService.acceptCreditRequest(created.getId(), "Dossier validé");

        ConsumerRecord<String, String> decisionRecord = awaitRecordByKey(decisionConsumer, created.getId());
        CreditEvent decisionEvent = jsonMapper.readValue(decisionRecord.value(), CreditEvent.class);
        assertEquals(accepted.getId(), decisionRecord.key());
        assertEquals(CreditEventType.CREDIT_ACCEPTED, decisionEvent.eventType());
        assertEquals(CreditStatus.ACCEPTED, decisionEvent.status());
        assertEquals("Dossier validé", decisionEvent.decisionComment());
        assertNotNull(decisionEvent.eventId());
        assertNotEquals(createdEvent.eventId(), decisionEvent.eventId());
    }

    @Test
    void rolledBackOrInvalidDecisionDoesNotPublishKafkaEvent() {
        CreditRequest created = creditService.createCreditRequest(CreditRequest.builder()
                .customerId(3L)
                .amount(new BigDecimal("5000.00"))
                .durationMonths(12)
                .type("PERSONAL")
                .build(), "ANGULAR");
        creditService.rejectCreditRequest(created.getId(), "Refus initial");

        // Drain initial decision event
        ConsumerRecord<String, String> firstDecision = awaitRecordByKey(decisionConsumer, created.getId());
        assertNotNull(firstDecision);

        // Second decision fails -> no Kafka event published
        assertThrows(CreditRequestAlreadyProcessedException.class, () ->
                creditService.acceptCreditRequest(created.getId(), "Tentative invalide"));

        // Rolled back creation transaction -> no Kafka event published
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        String rolledBackId = txTemplate.execute(status -> {
            CreditRequest temp = creditService.createCreditRequest(CreditRequest.builder()
                    .customerId(3L)
                    .amount(new BigDecimal("9999.00"))
                    .durationMonths(10)
                    .type("PERSONAL")
                    .build(), "ANGULAR");
            status.setRollbackOnly();
            return temp.getId();
        });

        ConsumerRecords<String, String> noDecisions = KafkaTestUtils.getRecords(decisionConsumer, Duration.ofMillis(700));
        for (ConsumerRecord<String, String> rec : noDecisions) {
            assertNotEquals(created.getId(), rec.key());
        }

        List<String> createdKeys = new ArrayList<>();
        ConsumerRecords<String, String> remainingCreated = KafkaTestUtils.getRecords(createdConsumer, Duration.ofMillis(700));
        for (ConsumerRecord<String, String> rec : remainingCreated) {
            createdKeys.add(rec.key());
        }
        assertTrue(!createdKeys.contains(rolledBackId));
    }

    private Consumer<String, String> createConsumer(String groupId, String topic) {
        Map<String, Object> props = KafkaTestUtils.consumerProps(embeddedKafkaBroker, groupId, false);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<String, String>(props).createConsumer();
        embeddedKafkaBroker.consumeFromAnEmbeddedTopic(consumer, topic);
        return consumer;
    }

    private ConsumerRecord<String, String> awaitRecordByKey(Consumer<String, String> consumer, String expectedKey) {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            ConsumerRecords<String, String> records = KafkaTestUtils.getRecords(consumer, Duration.ofMillis(500));
            for (ConsumerRecord<String, String> record : records) {
                if (expectedKey.equals(record.key())) {
                    return record;
                }
            }
        }
        throw new AssertionError("Expected Kafka record with key=" + expectedKey + " was not received in time");
    }
}
