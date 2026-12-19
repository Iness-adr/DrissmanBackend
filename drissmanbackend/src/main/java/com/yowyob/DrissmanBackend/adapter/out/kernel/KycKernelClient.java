package com.yowyob.DrissmanBackend.adapter.out.kernel;

import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

@Component
public class KycKernelClient extends AbstractKernelClient {

  public KycKernelClient(WebClient kernelWebClient) {
    super(kernelWebClient, "/api/kyc");
  }
}
