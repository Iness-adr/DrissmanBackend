package com.yowyob.DrissmanBackend.adapter.out.kernel;

import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

@Component
public class ResourceKernelClient extends AbstractKernelClient {

  public ResourceKernelClient(WebClient kernelWebClient) {
    super(kernelWebClient, "/api/resources");
  }
}
