package com.example.order_service.kafka;

import java.math.BigDecimal;

public class PaymentProcessedEvent {

    private String eventId;
    private String eventType;
    private int eventVersion;
    private String occurredAt;

    private Long orderId;
    private Long userId;

    private BigDecimal totalAmount;

    private String paymentStatus;

    private Long paymentId;
    private String currency;
    private String transactionId;
    private String providerStatus;
    private java.util.UUID checkoutSessionId;

    public PaymentProcessedEvent() {
    }

    public String getEventId() {
        return eventId;
    }

    public String getEventType() {
        return eventType;
    }

    public int getEventVersion() {
        return eventVersion;
    }

    public String getOccurredAt() {
        return occurredAt;
    }

    public Long getOrderId() {
        return orderId;
    }

    public Long getUserId() {
        return userId;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public String getPaymentStatus() {
        return paymentStatus;
    }

    public Long getPaymentId() {
        return paymentId;
    }

    public String getCurrency() {
        return currency;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public String getProviderStatus() {
        return providerStatus;
    }

    public java.util.UUID getCheckoutSessionId() {
        return checkoutSessionId;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public void setEventVersion(int eventVersion) {
        this.eventVersion = eventVersion;
    }

    public void setOccurredAt(String occurredAt) {
        this.occurredAt = occurredAt;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public void setPaymentStatus(String paymentStatus) {
        this.paymentStatus = paymentStatus;
    }

    public void setPaymentId(Long paymentId) {
        this.paymentId = paymentId;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public void setTransactionId(String transactionId) {
        this.transactionId = transactionId;
    }

    public void setProviderStatus(String providerStatus) {
        this.providerStatus = providerStatus;
    }

    public void setCheckoutSessionId(java.util.UUID checkoutSessionId) {
        this.checkoutSessionId = checkoutSessionId;
    }
}