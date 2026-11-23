
package com.example.order_service.kafka;

import com.example.order_service.entity.CheckoutSession;
import com.example.order_service.entity.Order;
import com.example.order_service.entity.ProcessedEvent;
import com.example.order_service.repository.CheckoutSessionRepository;
import com.example.order_service.repository.OrderRepository;
import com.example.order_service.repository.ProcessedEventRepository;
import org.springframework.kafka.annotation.BackOff;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Component
public class PaymentProcessedConsumer {

    private final OrderRepository orderRepository;
    private final CheckoutSessionRepository checkoutSessionRepository;
    private final ProcessedEventRepository processedEventRepository;

    public PaymentProcessedConsumer(
            OrderRepository orderRepository,
            CheckoutSessionRepository checkoutSessionRepository,
            ProcessedEventRepository processedEventRepository) {

        this.orderRepository = orderRepository;
        this.checkoutSessionRepository = checkoutSessionRepository;
        this.processedEventRepository = processedEventRepository;
    }

    @RetryableTopic(
            attempts = "4",
            backOff = @BackOff(delay = 2000, multiplier = 2.0),
            dltTopicSuffix = "-dlt"
    )
    @KafkaListener(
            topics = "payment-processed",
            groupId = "order-service")
    @Transactional
    public void consume(PaymentProcessedEvent event) {

        if (event == null
                || event.getEventId() == null
                || event.getEventId().isBlank()) {
            throw new IllegalArgumentException("Payment eventId is required");
        }

        if (processedEventRepository.existsByEventId(event.getEventId())) {
            return;
        }

        if (event.getEventType() == null
                || !"PAYMENT_PROCESSED".equals(event.getEventType())
                || event.getEventVersion() < 1
                || event.getOrderId() == null
                || event.getUserId() == null
                || event.getPaymentStatus() == null
                || event.getTotalAmount() == null) {
            throw new IllegalArgumentException(
                    "Invalid payment processed event fields");
        }

        Order order = orderRepository.findByIdForUpdate(event.getOrderId())
                .orElseThrow(() -> new IllegalStateException(
                        "Order not found: " + event.getOrderId()));

        if (!order.getUserId().equals(event.getUserId())) {
            throw new IllegalArgumentException(
                    "Payment event user does not match order");
        }

        if (order.getTotalAmount().compareTo(event.getTotalAmount()) != 0) {
            throw new IllegalArgumentException(
                    "Payment event amount does not match order");
        }

        boolean realCheckoutEvent = event.getEventVersion() >= 2;

        if (realCheckoutEvent) {

            if (event.getPaymentId() == null
                    || event.getTransactionId() == null
                    || event.getTransactionId().isBlank()
                    || event.getCurrency() == null
                    || !"CAD".equalsIgnoreCase(event.getCurrency())
                    || !"SUCCESS".equals(event.getPaymentStatus())
                    || event.getCheckoutSessionId() == null) {

                throw new IllegalArgumentException(
                        "Invalid real checkout payment success event");
            }

            CheckoutSession session = checkoutSessionRepository
                    .findByOrderIdForUpdate(order.getId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Checkout session not found for order "
                                    + order.getId()));

            if (!event.getCheckoutSessionId().equals(session.getId())) {
                throw new IllegalArgumentException(
                        "Payment event checkout session does not match order");
            }

            order.setStatus("COMPLETED");

            session.setStatus("COMPLETED");
            session.setCompletedAt(LocalDateTime.now());
            session.setLastActivityAt(LocalDateTime.now());
            session.setUpdatedAt(LocalDateTime.now());

            orderRepository.save(order);
            checkoutSessionRepository.save(session);

        } else {

            // Preserve legacy Saga event behavior.
            if ("COMPLETED".equals(event.getPaymentStatus())) {
                order.setStatus("COMPLETED");

            } else if ("FAILED".equals(event.getPaymentStatus())) {
                order.setStatus("PAYMENT_FAILED");

            } else if ("INVENTORY_FAILED".equals(event.getPaymentStatus())) {
                order.setStatus("INVENTORY_FAILED");

            } else {
                throw new IllegalStateException(
                        "Unknown payment status: " + event.getPaymentStatus());
            }

            orderRepository.save(order);
        }

        processedEventRepository.save(
                new ProcessedEvent(
                        event.getEventId(),
                        event.getEventType(),
                        LocalDateTime.now()));
    }

    @DltHandler
    public void handleDlt(PaymentProcessedEvent event) {
        // Existing DLT behavior is preserved.
        // Failed payloads remain available for manual review.
    }
}
