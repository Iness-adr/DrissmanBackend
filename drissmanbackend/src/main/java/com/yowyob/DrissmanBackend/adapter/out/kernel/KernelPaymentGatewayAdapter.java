package com.yowyob.DrissmanBackend.adapter.out.kernel;

import com.yowyob.DrissmanBackend.adapter.in.web.KernelApiException;
import com.yowyob.DrissmanBackend.application.port.out.PaymentGatewayPort;
import com.yowyob.DrissmanBackend.domain.model.Payment;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClientException;
import reactor.core.publisher.Mono;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Ordres de paiement du Kernel, au nom de l'application : la confirmation arrive sans utilisateur connecté. */
@Component
public class KernelPaymentGatewayAdapter implements PaymentGatewayPort {

  private static final Logger LOGGER = LoggerFactory.getLogger(KernelPaymentGatewayAdapter.class);
  /** Le Kernel ne documente pas ses statuts. Tout mot inconnu est traité comme « en cours » : il n'active rien. */
  private static final Set<String> SUCCESS = Set.of("SUCCESS", "SUCCEEDED", "SUCCESSFUL", "COMPLETED", "PAID");
  private static final Set<String> FAILURE = Set.of("FAILED", "CANCELLED", "CANCELED", "EXPIRED", "REJECTED", "DECLINED");
  private static final Set<String> WAITING = Set.of("PENDING", "CREATED", "INITIATED", "PROCESSING", "IN_PROGRESS");

  private final PaymentKernelClient payments;
  private final JsonMapper json;
  private final String serviceCode;
  private final String callbackUrl;

  public KernelPaymentGatewayAdapter(PaymentKernelClient payments, JsonMapper json,
      @Value("${drissman.payment.service-code}") String serviceCode,
      @Value("${drissman.payment.callback-url}") String callbackUrl) {
    this.payments = payments;
    this.json = json;
    this.serviceCode = serviceCode;
    this.callbackUrl = callbackUrl;
  }

  @Override
  public Mono<Order> create(Payment p, String description) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("idempotencyKey", p.id().toString());
    body.put("amount", p.amount());
    body.put("currency", "XAF");
    body.put("provider", p.method() == Payment.Method.CARD ? "STRIPE" : "MYCOOLPAY");
    body.put("method", p.method().name());
    body.put("description", description);
    if (p.payerPhone() != null) body.put("payerReference", p.payerPhone());
    if (!serviceCode.isBlank()) body.put("serviceCode", serviceCode);
    if (!callbackUrl.isBlank()) body.put("callbackUrl", callbackUrl);
    return read(payments.post("/orders", body))
        // Refus net : aucun ordre n'existe. Une panne ou un délai, au contraire, laisse le paiement en cours.
        .onErrorResume(KernelApiException.class, error -> refused(error.status()) ? Mono.fromSupplier(() -> {
          LOGGER.warn("Le Kernel refuse l'ordre du paiement {} ({})", p.id(), error.status());
          return new Order(null, Payment.Status.FAILED, null, null, null, null);
        }) : Mono.error(error));
  }

  private static boolean refused(int status) {
    return status >= 400 && status < 500 && status != 408 && status != 429;
  }

  @Override
  public Mono<Order> refresh(String orderId) {
    if (!orderId.matches("[A-Za-z0-9_-]{1,100}")) {
      return Mono.error(new KernelApiException(502, "Identifiant d'ordre inattendu"));
    }
    return read(payments.post("/orders/" + orderId + "/refresh", Map.of()));
  }

  private Mono<Order> read(Mono<String> call) {
    return call.onErrorMap(WebClientException.class,
            error -> new KernelApiException(502, "Kernel /api/payments est injoignable", error))
        .map(text -> {
          JsonNode envelope = json.readTree(text);
          JsonNode order = envelope.has("data") ? envelope.get("data") : envelope;
          if (order == null || text(order, "id") == null || text(order, "status") == null) {
            throw new KernelApiException(502, "Kernel /api/payments a répondu sans ordre");
          }
          JsonNode amount = order.get("amount");
          return new Order(text(order, "id"), outcome(text(order, "status")),
              amount == null || amount.isNull() ? null : new BigDecimal(amount.asString()), text(order, "currency"),
              text(order, "providerReference"), text(order, "redirectUrl"));
        })
        .onErrorMap(e -> e instanceof JacksonException || e instanceof NumberFormatException,
            error -> new KernelApiException(502, "Kernel /api/payments a envoyé une réponse illisible", error))
        .switchIfEmpty(Mono.error(() -> new KernelApiException(502, "Kernel /api/payments a répondu sans contenu")));
  }

  static Payment.Status outcome(String status) {
    String value = status.trim().toUpperCase(Locale.ROOT);
    if (SUCCESS.contains(value)) return Payment.Status.SUCCEEDED;
    if (FAILURE.contains(value)) return Payment.Status.FAILED;
    if (!WAITING.contains(value)) LOGGER.warn("Statut de paiement Kernel inconnu, laissé en cours : {}", value);
    return Payment.Status.PENDING;
  }

  private static String text(JsonNode node, String field) {
    JsonNode value = node.get(field);
    return value == null || value.isNull() ? null : value.asString();
  }
}
