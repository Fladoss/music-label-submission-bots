package com.musiclabel.telegrambot.telegram.config;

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
@EnableJpaRepositories(basePackages = "com.musiclabel.telegrambot.telegram.repository", // Replace with your
                                                                                        // repository package
        entityManagerFactoryRef = "telegramEntityManagerFactory", transactionManagerRef = "telegramTransactionManager")
public class TelegramDatabaseConfig {

    @Bean(name = "telegramDataSource")
    @ConfigurationProperties(prefix = "spring.datasource.telegram")
    DataSource dataSource() {
        return DataSourceBuilder.create().build();
    }

    @Bean(name = "telegramEntityManagerFactory")
    LocalContainerEntityManagerFactoryBean entityManagerFactory(
            @Autowired EntityManagerFactoryBuilder builder,
            @Qualifier("telegramDataSource") DataSource dataSource) {
        return builder
                .dataSource(dataSource)
                .packages("com.musiclabel.telegrambot.telegram.entity") // Replace with your entity package
                .persistenceUnit("telegram")
                .build();
    }

    @Bean(name = "telegramTransactionManager")
    PlatformTransactionManager transactionManager(
            @Qualifier("telegramEntityManagerFactory") EntityManagerFactory entityManagerFactory) {
        return new JpaTransactionManager(entityManagerFactory);
    }
}
