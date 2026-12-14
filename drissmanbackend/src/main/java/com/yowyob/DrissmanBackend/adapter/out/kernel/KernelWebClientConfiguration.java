package com.yowyob.DrissmanBackend.adapter.out.kernel;

import com.yowyob.DrissmanBackend.config.KernelClientProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class KernelWebClientConfiguration {

  @Bean
  WebClient kernelWebClient(KernelClientProperties properties) {
    return WebClient.builder()
        .baseUrl(properties.baseUrl())
        .defaultHeader("X-Client-Id", properties.clientId())
        .defaultHeader("X-Api-Key", properties.apiKey())
        .defaultHeader("X-Tenant-Id", properties.tenantId())
        .defaultHeader(HttpHeaders.ACCEPT, "application/json")
        .build();
  }
}
