package com.yowyob.DrissmanBackend.adapter.out.kernel;

import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

@Component
public class AuthKernelClient extends AbstractKernelClient {

  public AuthKernelClient(WebClient kernelWebClient) {
    super(kernelWebClient, "/api/auth");
  }
}
