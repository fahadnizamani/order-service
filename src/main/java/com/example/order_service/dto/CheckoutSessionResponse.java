package com.example.order_service.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public class CheckoutSessionResponse {

    private UUID checkoutSessionId;
    private Long orderId;
    private String status;
    private LocalDateTime expiresAt;
    private LocalDateTime lastActivityAt;
    private OrderSummaryResponse order;
    private LatestPaymentResponse latestPayment;

    public CheckoutSessionResponse() {}

    public CheckoutSessionResponse(UUID checkoutSessionId, Long orderId, String status,
                                   LocalDateTime expiresAt, LocalDateTime lastActivityAt,
                                   OrderSummaryResponse order, LatestPaymentResponse latestPayment) {
        this.checkoutSessionId = checkoutSessionId;
        this.orderId = orderId;
        this.status = status;
        this.expiresAt = expiresAt;
        this.lastActivityAt = lastActivityAt;
        this.order = order;
        this.latestPayment = latestPayment;
    }

    public UUID getCheckoutSessionId() { return checkoutSessionId; }
    public void setCheckoutSessionId(UUID checkoutSessionId) { this.checkoutSessionId = checkoutSessionId; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    public LocalDateTime getLastActivityAt() { return lastActivityAt; }
    public void setLastActivityAt(LocalDateTime lastActivityAt) { this.lastActivityAt = lastActivityAt; }
    public OrderSummaryResponse getOrder() { return order; }
    public void setOrder(OrderSummaryResponse order) { this.order = order; }
    public LatestPaymentResponse getLatestPayment() { return latestPayment; }
    public void setLatestPayment(LatestPaymentResponse latestPayment) { this.latestPayment = latestPayment; }
}

