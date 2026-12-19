package com.yowyob.DrissmanBackend.adapter.out.kernel;

import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

@Component
public class AddressesKernelClient extends AbstractKernelClient {

  public AddressesKernelClient(WebClient kernelWebClient) {
    super(kernelWebClient, "/api");
  }
}
