
package com.example.order_service.service;

import com.example.order_service.client.ProductClient;
import com.example.order_service.client.UserClient;
import com.example.order_service.dto.CreateOrderItemRequest;
import com.example.order_service.dto.CreateOrderRequest;
import com.example.order_service.dto.ProductResponse;
import com.example.order_service.dto.UserResponse;
import com.example.order_service.entity.Order;
import com.example.order_service.entity.OrderItem;
import com.example.order_service.entity.OutboxEvent;
import com.example.order_service.kafka.OrderCreatedEvent;
import com.example.order_service.kafka.OrderEventProducer;
import com.example.order_service.kafka.OrderItemEvent;
import com.example.order_service.repository.OrderRepository;
import com.example.order_service.repository.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class OrderService {

    private static final String PENDING_PAYMENT = "PENDING_PAYMENT";
    private static final String ORDER_CREATED = "ORDER_CREATED";

    private final OrderRepository orderRepository;
    private final ProductClient productClient;
    private final UserClient userClient;
    private final OrderEventProducer orderEventProducer;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public OrderService(
            OrderRepository orderRepository,
            ProductClient productClient,
            UserClient userClient,
            OrderEventProducer orderEventProducer,
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper) {

        this.orderRepository = orderRepository;
        this.productClient = productClient;
        this.userClient = userClient;
        this.orderEventProducer = orderEventProducer;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * Creates a draft order for the checkout session.
     *
     * IMPORTANT:
     * This method does not publish ORDER_CREATED.
     * Checkout may be opened without the customer placing the order.
     */
    @Transactional
    public Order placeOrder(
            Long userId,
            String authorizationHeader,
            CreateOrderRequest request) {

        validateItems(request);

        Order order = new Order();
        order.setUserId(userId);
        order.setStatus(PENDING_PAYMENT);

        populateOrderItems(order, authorizationHeader, request);

        return orderRepository.saveAndFlush(order);
    }

    /**
     * Updates the existing draft order using the latest cart.
     *
     * The caller must already hold the checkout-session lock.
     * We also lock the order row before changing its items.
     */
    @Transactional
    public Order updateDraftOrder(
            Long orderId,
            Long userId,
            String authorizationHeader,
            CreateOrderRequest request) {

        validateItems(request);

        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Order not found"));

        if (!order.getUserId().equals(userId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Order access denied");
        }

        if (!PENDING_PAYMENT.equals(order.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only draft orders can be updated");
        }

        // Order.items uses orphanRemoval=true.
        // Clearing the collection deletes the old order items.
        order.getItems().clear();

        populateOrderItems(order, authorizationHeader, request);

        return orderRepository.saveAndFlush(order);
    }

    /**
     * Creates the ORDER_CREATED outbox event after Payment Service
     * has persisted a payment attempt.
     *
     * This method is idempotent for a given order ID.
     */
    @Transactional
    public void publishOrderCreated(Long orderId) {

        Order order = orderRepository.findWithItemsById(orderId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Order not found"));

        String eventId = ORDER_CREATED + ":" + order.getId();

        if (outboxEventRepository.existsByEventId(eventId)) {
            return;
        }

        List<OrderItemEvent> itemEvents =
                order.getItems()
                        .stream()
                        .map(item -> new OrderItemEvent(
                                item.getProductId(),
                                item.getProductName(),
                                item.getUnitPrice(),
                                item.getQuantity(),
                                item.getSubtotal()))
                        .toList();

        OrderCreatedEvent event = new OrderCreatedEvent(
                eventId,
                ORDER_CREATED,
                1,
                Instant.now().toString(),
                order.getId(),
                order.getUserId(),
                order.getTotalAmount(),
                itemEvents
        );

        try {
            OutboxEvent outboxEvent = new OutboxEvent();

            outboxEvent.setEventId(eventId);
            outboxEvent.setEventType(ORDER_CREATED);
            outboxEvent.setTopic("order-created");
            outboxEvent.setPayload(
                    objectMapper.writeValueAsString(event));
            outboxEvent.setCreatedAt(LocalDateTime.now());
            outboxEvent.setPublished(false);

            outboxEventRepository.saveAndFlush(outboxEvent);

        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(
                    "Failed to serialize ORDER_CREATED event",
                    ex);
        }
    }

    /**
     * Existing email-based order creation method.
     */
    @Transactional
    public Order placeOrder(
            String email,
            String authorizationHeader,
            CreateOrderRequest request) {

        UserResponse user = userClient.getUserByEmail(
                email, authorizationHeader);

        return placeOrder(
                user.getId(),
                authorizationHeader,
                request);
    }

    private void validateItems(CreateOrderRequest request) {

        if (request == null
                || request.getItems() == null
                || request.getItems().isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "At least one order item is required");
        }
    }

    private void populateOrderItems(
            Order order,
            String authorizationHeader,
            CreateOrderRequest request) {

        BigDecimal total = BigDecimal.ZERO;

        for (CreateOrderItemRequest requestedItem : request.getItems()) {

            if (requestedItem.getProductId() == null
                    || requestedItem.getQuantity() <= 0) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Product ID and a positive quantity are required");
            }

            ProductResponse product = productClient.getProduct(
                    requestedItem.getProductId(),
                    authorizationHeader);

            if (product.getQuantity() < requestedItem.getQuantity()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Insufficient inventory for product: "
                                + product.getName());
            }

            BigDecimal subtotal = product.getPrice().multiply(
                    BigDecimal.valueOf(requestedItem.getQuantity()));

            OrderItem orderItem = new OrderItem(
                    product.getId(),
                    product.getName(),
                    product.getPrice(),
                    requestedItem.getQuantity(),
                    subtotal);

            order.addItem(orderItem);
            total = total.add(subtotal);
        }

        order.setTotalAmount(total);
    }
}
