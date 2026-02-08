package com.musiclabel.discordbot.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.musiclabel.discordbot.bot.DiscordBot;

import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@Slf4j
public class BotConfiguration {

    @Value("${discord.bot.token}")
    private String BOT_TOKEN;

    @Bean
    JDA jda(DiscordBot discordBot) {
        try {
            log.info("Trying to initialize the bot with token {}",
                    new StringBuilder(BOT_TOKEN).substring(0, 10) + "...");

            // init JDA with the bot's token
            return JDABuilder.createDefault(BOT_TOKEN)
                    .addEventListeners(discordBot)
                    .enableIntents(GatewayIntent.MESSAGE_CONTENT)
                    .build();
        } catch (RuntimeException e) {
            log.error("Error initializing the JDA bean: {}", e.getMessage());

            return null;
        }
    }

    @Bean
    ObjectMapper mapper() {
        return new ObjectMapper();
    }
}