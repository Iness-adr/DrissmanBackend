package com.yowyob.DrissmanBackend.config;

import com.yowyob.DrissmanBackend.adapter.in.web.CurrentUserResolver;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.reactive.config.WebFluxConfigurer;
import org.springframework.web.reactive.result.method.annotation.ArgumentResolverConfigurer;

@Configuration
@EnableScheduling
public class WebConfiguration implements WebFluxConfigurer {

    private final CurrentUserResolver currentUser;

    public WebConfiguration(CurrentUserResolver currentUser) {
        this.currentUser = currentUser;
    }

    @Override
    public void configureArgumentResolvers(ArgumentResolverConfigurer configurer) {
        configurer.addCustomResolver(currentUser);
    }
}
