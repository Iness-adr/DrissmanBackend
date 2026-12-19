package com.yowyob.DrissmanBackend.adapter.out.kernel;

import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

@Component
public class ActorKernelClient extends AbstractKernelClient {

  public ActorKernelClient(WebClient kernelWebClient) {
    super(kernelWebClient, "/api/actors");
  }
}
