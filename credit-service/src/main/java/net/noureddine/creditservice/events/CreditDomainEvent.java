package net.noureddine.creditservice.events;

public record CreditDomainEvent(
        String topic,
        CreditEvent event
) {
}
