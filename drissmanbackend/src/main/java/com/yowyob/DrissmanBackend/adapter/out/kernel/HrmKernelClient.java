package com.yowyob.DrissmanBackend.adapter.out.kernel;

import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

@Component
public class HrmKernelClient extends AbstractKernelClient {

  public HrmKernelClient(WebClient kernelWebClient) {
    super(kernelWebClient, "/api/v1/hrm");
  }
}
