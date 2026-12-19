package com.yowyob.DrissmanBackend.adapter.out.kernel;

import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

@Component
public class OrganizationKernelClient extends AbstractKernelClient {

  public OrganizationKernelClient(WebClient kernelWebClient) {
    super(kernelWebClient, "/api/organizations");
  }
}
