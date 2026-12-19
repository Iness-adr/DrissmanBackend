package com.yowyob.DrissmanBackend.config;

import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({KernelClientProperties.class, RedisRuntimeProperties.class,
        KafkaRuntimeProperties.class, ElasticsearchRuntimeProperties.class})
public class ApplicationConfiguration {

    /** Précision d'une milliseconde : ce que l'API renvoie est exactement ce que PostgreSQL relira. */
    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofMillis(1));
    }
}
