package com.musiclabel.telegrambot.discord.config;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.boot.orm.jpa.EntityManagerFactoryBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import javax.sql.DataSource;

@Configuration
@EnableTransactionManagement
@EnableJpaRepositories(basePackages = "com.musiclabel.telegrambot.discord.repository", // Replace with your
                                                                                       // repository package
        entityManagerFactoryRef = "discordEntityManagerFactory", transactionManagerRef = "discordTransactionManager")
public class DiscordDatabaseConfig {

    @Bean(name = "discordDataSource")
    @ConfigurationProperties(prefix = "spring.datasource.discord")
    DataSource dataSource() {
        return DataSourceBuilder.create().build();
    }

    @Bean(name = "discordEntityManagerFactory")
    LocalContainerEntityManagerFactoryBean entityManagerFactory(
            @Autowired EntityManagerFactoryBuilder builder,
            @Qualifier("discordDataSource") DataSource dataSource) {
        return builder
                .dataSource(dataSource)
                .packages("com.musiclabel.telegrambot.discord.entity") // Replace with your entity package
                .persistenceUnit("discord")
                .build();
    }

    @Bean(name = "discordTransactionManager")
    PlatformTransactionManager transactionManager(
            @Qualifier("discordEntityManagerFactory") EntityManagerFactory entityManagerFactory) {
        return new JpaTransactionManager(entityManagerFactory);
    }
}