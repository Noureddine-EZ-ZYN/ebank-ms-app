package net.noureddine.creditservice.exceptions;

public class CreditRequestNotFoundException extends RuntimeException {
    public CreditRequestNotFoundException(String id) {
        super("Credit request not found with id " + id);
    }
}
