package net.noureddine.creditservice.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.json.JsonMapper;

@Component
public class CreditKafkaEventListener {
    private static final Logger log = LoggerFactory.getLogger(CreditKafkaEventListener.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final JsonMapper jsonMapper;

    public CreditKafkaEventListener(KafkaTemplate<String, String> kafkaTemplate,
                                    JsonMapper jsonMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.jsonMapper = jsonMapper;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onCreditDomainEvent(CreditDomainEvent domainEvent) {
        CreditEvent event = domainEvent.event();
        String key = event.requestId();
        try {
            String payload = jsonMapper.writeValueAsString(event);
            kafkaTemplate.send(domainEvent.topic(), key, payload).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Échec publication Kafka (topic={}, key={}, eventId={}): {}",
                            domainEvent.topic(), key, event.eventId(), ex.getMessage());
                } else if (result != null) {
                    log.info("Événement crédit publié sur Kafka (topic={}, key={}, eventId={}, type={}, partition={}, offset={})",
                            domainEvent.topic(),
                            key,
                            event.eventId(),
                            event.eventType(),
                            result.getRecordMetadata().partition(),
                            result.getRecordMetadata().offset());
                }
            });
        } catch (Exception e) {
            log.error("Impossible d'envoyer l'événement Kafka (topic={}, key={}, eventId={}): {}",
                    domainEvent.topic(), key, event.eventId(), e.getMessage());
        }
    }
}
