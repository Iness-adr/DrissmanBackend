package com.yowyob.DrissmanBackend.adapter.out.kernel;

import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

@Component
public class RolesKernelClient extends AbstractKernelClient {

  public RolesKernelClient(WebClient kernelWebClient) {
    super(kernelWebClient, "/api/roles");
  }
}
