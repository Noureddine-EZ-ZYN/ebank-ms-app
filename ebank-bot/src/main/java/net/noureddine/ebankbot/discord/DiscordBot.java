//package net.noureddine.ebankbot.discord;
//
//import com.zgamelogic.discord.annotations.DiscordController;
//import com.zgamelogic.discord.annotations.DiscordMapping;
//import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
//import net.noureddine.ebankbot.agents.EbankAIAgent;
//import org.springframework.ai.chat.prompt.Prompt;
//
//@DiscordController
//public class DiscordBot {
//    private EbankAIAgent ebankAIAgent;
//
//    public DiscordBot(EbankAIAgent ebankAIAgent) {
//        this.ebankAIAgent = ebankAIAgent;
//    }
//    @DiscordMapping
//    private void perform(MessageReceivedEvent event){
//        System.out.println(event);
//        if (event.getAuthor().isBot()) return;
//        String query = event.getMessage().getContentRaw();
//        String conversationId = "discord-" + event.getAuthor().getId();
//        String response = ebankAIAgent.chat(new Prompt(query),conversationId);
//        event.getChannel().sendMessage(response).queue();
//    }
//}
