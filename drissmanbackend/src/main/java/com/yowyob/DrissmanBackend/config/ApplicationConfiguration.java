package com.yowyob.DrissmanBackend.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(KernelClientProperties.class)
public class ApplicationConfiguration {
}

