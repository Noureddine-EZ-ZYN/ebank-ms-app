package net.noureddine.ebankbot.exceptions;

/**
 * Signale que le microservice de credit (ou son serveur MCP) est indisponible
 * pendant une operation demandee via le chatbot. Le message porte la reference
 * de trace a communiquer au client et a retrouver dans les logs.
 */
public class CreditServiceUnavailableException extends RuntimeException {

    private static final String USER_MESSAGE_TEMPLATE =
            "Le service de crédit est momentanément indisponible. "
                    + "Votre demande n'a pas été enregistrée. "
                    + "Merci de réessayer dans quelques instants. "
                    + "Référence technique : %s";

    private final String traceId;

    public CreditServiceUnavailableException(String traceId, Throwable cause) {
        super("Le service de crédit est indisponible (traceId=" + traceId + ")", cause);
        this.traceId = traceId;
    }

    public String traceId() {
        return traceId;
    }

    public String userMessage() {
        return USER_MESSAGE_TEMPLATE.formatted(traceId);
    }
}
