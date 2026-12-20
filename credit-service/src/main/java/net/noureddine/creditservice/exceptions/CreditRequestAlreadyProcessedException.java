package net.noureddine.creditservice.exceptions;

import net.noureddine.creditservice.entities.CreditStatus;

public class CreditRequestAlreadyProcessedException extends RuntimeException {
    public CreditRequestAlreadyProcessedException(String id, CreditStatus status) {
        super("Credit request " + id + " has already been processed (status=" + status + ")");
    }
}
