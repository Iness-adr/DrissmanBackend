package com.yowyob.DrissmanBackend.adapter.out.kernel;

import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

@Component
public class MaterialStockKernelClient extends AbstractKernelClient {

  public MaterialStockKernelClient(WebClient kernelWebClient) {
    super(kernelWebClient, "/api/material-stock");
  }
}
