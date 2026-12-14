package com.yowyob.DrissmanBackend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "yowyob.kernel")
public record KernelClientProperties(String baseUrl, String clientId, String apiKey, String tenantId) {
}

