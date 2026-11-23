package com.example.order_service.controller;

import com.example.order_service.dto.CheckoutSessionResponse;
import com.example.order_service.dto.CreateOrderRequest;
import com.example.order_service.security.OrderJwtValidator;
import com.example.order_service.service.CheckoutSessionService;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/checkout-sessions")
public class CheckoutSessionController {

    private final CheckoutSessionService service;
    private final OrderJwtValidator jwtValidator;

    public CheckoutSessionController(CheckoutSessionService service, OrderJwtValidator jwtValidator) {
        this.service = service;
        this.jwtValidator = jwtValidator;
    }

    @PostMapping
    public CheckoutSessionResponse createOrRecover(
            @RequestHeader(value = "X-User-Email", required = false) String email,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader,
            @RequestBody(required = false) CreateOrderRequest request) {

        String authenticatedEmail = jwtValidator.validateAndExtractEmail(authorizationHeader, email);
        return service.createOrRecover(authenticatedEmail, authorizationHeader, request);
    }

    @GetMapping("/active")
    public CheckoutSessionResponse getActive(
            @RequestHeader(value = "X-User-Email", required = false) String email,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader) {

        String authenticatedEmail = jwtValidator.validateAndExtractEmail(authorizationHeader, email);
        return service.getActive(authenticatedEmail, authorizationHeader);
    }

    @GetMapping("/{sessionId}")
    public CheckoutSessionResponse getById(
            @PathVariable UUID sessionId,
            @RequestHeader(value = "X-User-Email", required = false) String email,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader) {

        String authenticatedEmail = jwtValidator.validateAndExtractEmail(authorizationHeader, email);
        return service.getById(sessionId, authenticatedEmail, authorizationHeader);
    }

    @PostMapping("/{sessionId}/abandon")
    public CheckoutSessionResponse abandon(
            @PathVariable UUID sessionId,
            @RequestHeader(value = "X-User-Email", required = false) String email,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader) {

        String authenticatedEmail = jwtValidator.validateAndExtractEmail(authorizationHeader, email);
        return service.abandon(sessionId, authenticatedEmail, authorizationHeader);
    }

    @PostMapping("/orders/{orderId}/payment-start")
    public void beginPaymentStart(
            @PathVariable Long orderId,
            @RequestHeader(value = "X-User-Email", required = false) String email,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader) {
        String authenticatedEmail = jwtValidator.validateAndExtractEmail(authorizationHeader, email);
        service.beginPaymentStart(orderId, authenticatedEmail, authorizationHeader);
    }

    @PostMapping("/orders/{orderId}/payment-stop")
    public void finishPaymentStart(
            @PathVariable Long orderId,
            @RequestHeader(value = "X-User-Email", required = false) String email,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader) {
        String authenticatedEmail = jwtValidator.validateAndExtractEmail(authorizationHeader, email);
        service.finishPaymentStart(orderId, authenticatedEmail, authorizationHeader);
    }
}
