package com.example.order_service.dto;

import java.math.BigDecimal;

public class OrderSummaryResponse {

    private Long id;
    private Long userId;
    private BigDecimal totalAmount;
    private String status;
    private java.util.List<OrderItemSummaryResponse> items = java.util.List.of();
    private java.util.UUID checkoutSessionId;
    private String checkoutSessionStatus;
    private Boolean checkoutSessionEligible;

    public OrderSummaryResponse() {
    }

    public OrderSummaryResponse(Long id, Long userId, BigDecimal totalAmount, String status) {
        this.id = id;
        this.userId = userId;
        this.totalAmount = totalAmount;
        this.status = status;
    }

    public OrderSummaryResponse(Long id, Long userId, BigDecimal totalAmount, String status,
                                java.util.List<OrderItemSummaryResponse> items) {
        this.id = id;
        this.userId = userId;
        this.totalAmount = totalAmount;
        this.status = status;
        this.items = items;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public java.util.List<OrderItemSummaryResponse> getItems() {
        return items;
    }

    public void setItems(java.util.List<OrderItemSummaryResponse> items) {
        this.items = items;
    }

    public java.util.UUID getCheckoutSessionId() { return checkoutSessionId; }
    public void setCheckoutSessionId(java.util.UUID checkoutSessionId) { this.checkoutSessionId = checkoutSessionId; }
    public String getCheckoutSessionStatus() { return checkoutSessionStatus; }
    public void setCheckoutSessionStatus(String checkoutSessionStatus) { this.checkoutSessionStatus = checkoutSessionStatus; }
    public Boolean getCheckoutSessionEligible() { return checkoutSessionEligible; }
    public void setCheckoutSessionEligible(Boolean checkoutSessionEligible) { this.checkoutSessionEligible = checkoutSessionEligible; }
}
