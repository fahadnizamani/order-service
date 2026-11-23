package com.example.order_service.client;

import com.example.order_service.dto.LatestPaymentResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
public class PaymentClient {

    private final RestClient restClient;

    public PaymentClient(@Qualifier("loadBalancedRestClientBuilder") RestClient.Builder builder) {
        this.restClient = builder.baseUrl("http://PAYMENT-SERVICE").build();
    }

    public LatestPaymentResponse getLatestPayment(Long orderId, String authorizationHeader, String xUserEmail) {
        try {
            return restClient.get()
                    .uri("/api/payments/orders/{orderId}/latest", orderId)
                    .header("Authorization", authorizationHeader)
                    .header("X-User-Email", xUserEmail)
                    .retrieve()
                    .onStatus(status -> status.value() == 404, (request, response) -> {
                        throw new PaymentNotFoundException();
                    })
                    .onStatus(status -> status.value() == 401,
                            (request, response) -> { throw new PaymentServiceUnauthorizedException(); })
                    .onStatus(status -> status.value() == 403,
                            (request, response) -> { throw new PaymentServiceForbiddenException(); })
                    .onStatus(HttpStatusCode::is5xxServerError,
                            (request, response) -> { throw new PaymentServiceUnavailableException(); })
                    .body(LatestPaymentResponse.class);
        } catch (PaymentNotFoundException ex) {
            return null;
        }
    }

    public static class PaymentNotFoundException extends RuntimeException {}
    public static class PaymentServiceUnauthorizedException extends RuntimeException {}
    public static class PaymentServiceForbiddenException extends RuntimeException {}
    public static class PaymentServiceUnavailableException extends RuntimeException {}
}
