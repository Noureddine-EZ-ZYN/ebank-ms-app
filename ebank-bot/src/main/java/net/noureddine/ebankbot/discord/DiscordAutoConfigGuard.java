package net.noureddine.ebankbot.discord;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

public class DiscordAutoConfigGuard implements EnvironmentPostProcessor, Ordered {
    private static final String DISCORD_BOT_AUTOCONFIG = "com.zgamelogic.discord.components.DiscordBot";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String token = environment.getProperty("discord.token");
        if (token != null && !token.isBlank()) {
            return;
        }
        String existingExclude = environment.getProperty("spring.autoconfigure.exclude");
        String updatedExclude = (existingExclude == null || existingExclude.isBlank())
                ? DISCORD_BOT_AUTOCONFIG
                : existingExclude + "," + DISCORD_BOT_AUTOCONFIG;

        environment.getPropertySources().addFirst(new MapPropertySource(
                "discordAutoConfigGuard",
                Map.of("spring.autoconfigure.exclude", updatedExclude)
        ));
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
