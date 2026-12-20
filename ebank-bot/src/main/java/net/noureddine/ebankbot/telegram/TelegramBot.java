package net.noureddine.ebankbot.telegram;

import jakarta.annotation.PostConstruct;
import net.noureddine.ebankbot.agents.EbankAIAgent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.api.methods.ActionType;
import org.telegram.telegrambots.meta.api.methods.GetMe;
import org.telegram.telegrambots.meta.api.methods.send.SendChatAction;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

import java.util.Optional;

@Component
public class TelegramBot extends TelegramLongPollingBot {
    private static final Logger log = LoggerFactory.getLogger(TelegramBot.class);
    private static final int TELEGRAM_MAX_MESSAGE_LENGTH = 4000;

    private final EbankAIAgent aiAgent;
    private final CustomerLinkClient customerLinkClient;
    private final String telegramBotToken;
    private volatile String botUsername;
    private volatile boolean registered = false;

    public TelegramBot(
            EbankAIAgent aiAgent,
            CustomerLinkClient customerLinkClient,
            @Value("${telegram.token:}") String telegramBotToken,
            @Value("${telegram.bot.username:ebank_bot}") String configuredUsername) {
        super(telegramBotToken);
        this.aiAgent = aiAgent;
        this.customerLinkClient = customerLinkClient;
        this.telegramBotToken = telegramBotToken;
        this.botUsername = configuredUsername == null ? "" : configuredUsername.trim();
    }

    @PostConstruct
    public void registerTelegramBot() {
        if (!isTokenConfigured()) {
            log.warn("Telegram bot non enregistré : configurez la propriété telegram.token / TELEGRAM_TOKEN.");
            return;
        }
        try {
            TelegramBotsApi api = new TelegramBotsApi(DefaultBotSession.class);
            api.registerBot(this);
            this.registered = true;
            try {
                User me = execute(new GetMe());
                if (me != null && me.getUserName() != null && !me.getUserName().isBlank()) {
                    this.botUsername = me.getUserName();
                }
            } catch (TelegramApiException e) {
                log.warn("Impossible de récupérer le nom d'utilisateur du bot Telegram: {}", e.getMessage());
            }
            log.info("Telegram bot enregistré avec succès (@{}).", this.botUsername);
        } catch (TelegramApiException e) {
            log.error("Erreur lors de l'enregistrement du bot Telegram: {}", e.getMessage(), e);
        }
    }

    @Override
    public String getBotUsername() {
        return botUsername.isBlank() ? "ebank_bot" : botUsername;
    }

    public boolean isRegistered() {
        return registered;
    }

    public String getResolvedBotUsername() {
        return botUsername;
    }

    @Override
    public void onUpdateReceived(Update telegramRequest) {
        if (telegramRequest == null || !telegramRequest.hasMessage() || !telegramRequest.getMessage().hasText()) {
            return;
        }

        Long chatId = telegramRequest.getMessage().getChatId();
        String messageText = telegramRequest.getMessage().getText().trim();
        User from = telegramRequest.getMessage().getFrom();
        String username = from != null ? from.getUserName() : null;
        String displayName = buildDisplayName(from);

        try {
            sendTypingAction(chatId);
            String reply = handleIncomingText(chatId, messageText, username, displayName);
            sendTextMessage(chatId, reply);
        } catch (Exception e) {
            log.error("Erreur lors du traitement du message Telegram (chatId={}): {}", chatId, e.getMessage(), e);
            sendTextMessage(chatId, "Une erreur technique est survenue. Veuillez réessayer dans un instant.");
        }
    }

    String handleIncomingText(Long chatId, String messageText, String username, String displayName) {
        if (messageText.startsWith("/start")) {
            String arg = messageText.length() > 6 ? messageText.substring(6).trim() : "";
            if (!arg.isEmpty()) {
                return verifyLinkCode(arg, chatId, username, displayName);
            }
            return handleStartWithoutCode(chatId);
        }

        if (messageText.startsWith("/link")) {
            String code = messageText.length() > 5 ? messageText.substring(5).trim() : "";
            if (code.isEmpty()) {
                return "Veuillez préciser le code généré depuis Angular. Exemple : /link EBK-ABC123";
            }
            return verifyLinkCode(code, chatId, username, displayName);
        }

        if ("/myid".equalsIgnoreCase(messageText) || "/id".equalsIgnoreCase(messageText)) {
            Optional<LinkedCustomerInfo> linked = customerLinkClient.findByTelegramChatId(chatId);
            if (linked.isPresent()) {
                LinkedCustomerInfo info = linked.get();
                return "Votre Chat ID Telegram est : " + chatId
                        + "\nCompte associé : " + info.customerName() + " (Client #" + info.customerId() + ").";
            }
            return "Votre Chat ID Telegram est : " + chatId
                    + "\nCe compte n'est pas encore associé à un profil E-Bank.";
        }

        if ("/unlink".equalsIgnoreCase(messageText)) {
            customerLinkClient.unlinkByChatId(chatId);
            return "Votre compte Telegram a été dissocié de votre profil E-Bank.";
        }

        Optional<LinkedCustomerInfo> linkedCustomer = customerLinkClient.findByTelegramChatId(chatId);
        if (linkedCustomer.isEmpty()) {
            return buildUnlinkedInstructions(chatId);
        }

        LinkedCustomerInfo customer = linkedCustomer.get();
        return aiAgent.chatForLinkedCustomer(messageText, "telegram-" + chatId, customer);
    }

    private String handleStartWithoutCode(Long chatId) {
        Optional<LinkedCustomerInfo> linkedCustomer = customerLinkClient.findByTelegramChatId(chatId);
        if (linkedCustomer.isPresent()) {
            LinkedCustomerInfo info = linkedCustomer.get();
            return "Bonjour " + info.customerName() + " !\n"
                    + "Votre compte Telegram est déjà associé à votre identité E-Bank (Client #" + info.customerId() + ").\n"
                    + "Vous pouvez par exemple demander un crédit en précisant le montant et la durée, ou consulter vos demandes existantes.";
        }
        return buildUnlinkedInstructions(chatId);
    }

    private String verifyLinkCode(String code, Long chatId, String username, String displayName) {
        try {
            LinkedCustomerInfo linked = customerLinkClient.verifyLinkCode(code, chatId, username, displayName);
            return "✅ Votre compte Telegram est maintenant associé à votre identité E-Bank : "
                    + linked.customerName() + " (Client #" + linked.customerId() + ").\n\n"
                    + "Vous pouvez maintenant demander un crédit directement ici en indiquant le montant et la durée souhaités.";
        } catch (HttpClientErrorException e) {
            return "❌ Association impossible : code invalide ou expiré. Générez un nouveau code depuis votre session Angular E-Bank.";
        }
    }

    private String buildUnlinkedInstructions(Long chatId) {
        return "⚠️ Votre compte Telegram n'est pas encore associé à votre identité E-Bank.\n\n"
                + "Pour l'associer :\n"
                + "1. Connectez-vous sur votre session Angular E-Bank.\n"
                + "2. Ouvrez l'onglet Telegram et générez un code d'association.\n"
                + "3. Envoyez ici la commande : /link VOTRE_CODE\n\n"
                + "(Ou utilisez votre Chat ID Telegram dans Angular : " + chatId + ")";
    }

    private boolean isTokenConfigured() {
        return telegramBotToken != null
                && !telegramBotToken.isBlank()
                && !"YOUR_TELEGRAM_TOKEN".equals(telegramBotToken.trim());
    }

    private String buildDisplayName(User user) {
        if (user == null) {
            return null;
        }
        String first = user.getFirstName() != null ? user.getFirstName().trim() : "";
        String last = user.getLastName() != null ? user.getLastName().trim() : "";
        String full = (first + " " + last).trim();
        return full.isEmpty() ? user.getUserName() : full;
    }

    private void sendTypingAction(Long chatId) {
        SendChatAction action = new SendChatAction();
        action.setChatId(chatId.toString());
        action.setAction(ActionType.TYPING);
        try {
            execute(action);
        } catch (TelegramApiException e) {
            log.debug("Erreur lors de l'envoi de l'indicateur de saisie: {}", e.getMessage());
        }
    }

    private void sendTextMessage(Long chatId, String text) {
        String content = (text == null || text.isBlank()) ? "Réponse vide." : text;
        for (int start = 0; start < content.length(); start += TELEGRAM_MAX_MESSAGE_LENGTH) {
            int end = Math.min(start + TELEGRAM_MAX_MESSAGE_LENGTH, content.length());
            SendMessage message = new SendMessage();
            message.setChatId(chatId.toString());
            message.setText(content.substring(start, end));
            try {
                execute(message);
            } catch (TelegramApiException e) {
                log.error("Erreur lors de l'envoi du message Telegram: {}", e.getMessage(), e);
                break;
            }
        }
    }
}
