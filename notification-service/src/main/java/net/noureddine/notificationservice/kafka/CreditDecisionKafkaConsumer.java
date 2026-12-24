package net.noureddine.notificationservice.kafka;

import net.noureddine.notificationservice.events.CreditDecisionEvent;
import net.noureddine.notificationservice.service.NotificationService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class CreditDecisionKafkaConsumer {
    private static final Logger log = LoggerFactory.getLogger(CreditDecisionKafkaConsumer.class);

    private final NotificationService notificationService;
    private final JsonMapper jsonMapper;

    public CreditDecisionKafkaConsumer(NotificationService notificationService, JsonMapper jsonMapper) {
        this.notificationService = notificationService;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(
            topics = {
                    "${ebank.kafka.topics.credit-created:credit-created-events}",
                    "${ebank.kafka.topics.credit-decision:credit-decision-events}"
            },
            groupId = "${spring.kafka.consumer.group-id:notification-service-group}"
    )
    public void onCreditEvent(ConsumerRecord<String, String> record) {
        try {
            CreditDecisionEvent event = jsonMapper.readValue(record.value(), CreditDecisionEvent.class);
            log.info("Événement crédit reçu (topic={}, key={}, eventId={}, type={}, status={})",
                    record.topic(), record.key(), event.eventId(), event.eventType(), event.status());
            notificationService.handleCreditEvent(event);
        } catch (Exception e) {
            log.error("Erreur désérialisation événement Kafka (topic={}, key={}, offset={}): {}",
                    record.topic(), record.key(), record.offset(), e.getMessage(), e);
        }
    }
}
