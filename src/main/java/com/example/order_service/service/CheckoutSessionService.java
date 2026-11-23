
package com.example.order_service.service;

import com.example.order_service.client.PaymentClient;
import com.example.order_service.client.UserClient;
import com.example.order_service.dto.CheckoutSessionResponse;
import com.example.order_service.dto.CreateOrderItemRequest;
import com.example.order_service.dto.CreateOrderRequest;
import com.example.order_service.dto.LatestPaymentResponse;
import com.example.order_service.dto.OrderItemSummaryResponse;
import com.example.order_service.dto.OrderSummaryResponse;
import com.example.order_service.dto.UserResponse;
import com.example.order_service.entity.CheckoutSession;
import com.example.order_service.entity.Order;
import com.example.order_service.repository.CheckoutSessionRepository;
import com.example.order_service.repository.OrderRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class CheckoutSessionService {

    private final CheckoutSessionRepository checkoutSessionRepository;
    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final UserClient userClient;
    private final PaymentClient paymentClient;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final long sessionTtlHours;

    public CheckoutSessionService(
            CheckoutSessionRepository checkoutSessionRepository,
            OrderRepository orderRepository,
            OrderService orderService,
            UserClient userClient,
            PaymentClient paymentClient,
            JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate,
            @Value("${checkout.session.ttl-hours:24}") long sessionTtlHours) {

        this.checkoutSessionRepository = checkoutSessionRepository;
        this.orderRepository = orderRepository;
        this.orderService = orderService;
        this.userClient = userClient;
        this.paymentClient = paymentClient;
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.sessionTtlHours = sessionTtlHours;
    }

    /**
     * Creates or recovers a checkout session using the latest cart.
     *
     * Unlike the previous implementation, an existing active session
     * is not automatically returned with its old order snapshot.
     */
    public CheckoutSessionResponse createOrRecover(
            String authenticatedEmail,
            String authorizationHeader,
            CreateOrderRequest request) {

        validateCartRequest(request);

        UserResponse user = userClient.getUserByEmail(
                authenticatedEmail, authorizationHeader);

        Optional<CheckoutSession> initialActive =
                checkoutSessionRepository
                        .findFirstByUserIdAndStatusOrderByCreatedAtDesc(
                                user.getId(), "ACTIVE");

        LatestPaymentResponse initialPayment = null;

        if (initialActive.isPresent()) {
            initialPayment = getLatestPayment(
                    initialActive.get().getOrderId(),
                    authorizationHeader,
                    authenticatedEmail);
        }

        final LatestPaymentResponse paymentSnapshot = initialPayment;
        final UUID initialSessionId = initialActive
                .map(CheckoutSession::getId)
                .orElse(null);

        final CheckoutSession[] result = new CheckoutSession[1];

        try {
            transactionTemplate.executeWithoutResult(status -> {

                // Serialize checkout creation/update for this user.
                acquireUserLock(user.getId());

                Optional<CheckoutSession> active =
                        checkoutSessionRepository
                                .findActiveByUserIdForUpdate(user.getId());

                if (active.isPresent()) {

                    CheckoutSession session = active.get();

                    LatestPaymentResponse latest =
                            session.getId().equals(initialSessionId)
                                    ? paymentSnapshot
                                    : null;

                    // A payment start may have won the race.
                    // Never change the order snapshot in that case.
                    if (session.isPaymentStartInProgress()) {
                        result[0] = session;
                        return;
                    }

                    LocalDateTime now = LocalDateTime.now();

                    boolean expired =
                            session.getExpiresAt().isBefore(now);

                    if (expired
                            && !isUnresolved(latest)
                            && !"SUCCESS".equals(latestStatus(latest))) {

                        abandonOrExpireLocked(
                                session, "EXPIRED");

                        result[0] = createNewSession(
                                user.getId(), authorizationHeader, request);
                        return;
                    }

                    // No persisted payment attempt:
                    // update the same draft Order and keep the same session.
                    if (latest == null) {

                        Order order = orderRepository
                                .findById(session.getOrderId())
                                .orElseThrow(() ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Order not found"));

                        if ("PENDING_PAYMENT".equals(order.getStatus())) {

                            orderService.updateDraftOrder(
                                    order.getId(),
                                    user.getId(),
                                    authorizationHeader,
                                    request);

                            session.setLastActivityAt(now);
                            session.setExpiresAt(
                                    now.plusHours(sessionTtlHours));
                            session.setUpdatedAt(now);

                            checkoutSessionRepository.saveAndFlush(session);
                        }

                        result[0] = session;
                        return;
                    }

                    // A failed payment with an unchanged cart can be retried.
                    if ("FAILED".equals(latestStatus(latest))) {

                        Order order = orderRepository
                                .findWithItemsById(session.getOrderId())
                                .orElseThrow(() ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Order not found"));

                        if (cartMatchesOrder(request, order)) {
                            result[0] = session;
                            return;
                        }

                        // The cart changed after the failed payment.
                        // Retire the old checkout and create a new one.
                        abandonOrExpireLocked(session, "ABANDONED");

                        result[0] = createNewSession(
                                user.getId(), authorizationHeader, request);
                        return;
                    }

                    // INITIATED, PROCESSING, UNKNOWN or SUCCESS:
                    // preserve the payment's original order snapshot.
                    result[0] = session;
                    return;
                }

                result[0] = createNewSession(
                        user.getId(), authorizationHeader, request);
            });

        } catch (DataIntegrityViolationException ex) {

            Optional<CheckoutSession> winning =
                    checkoutSessionRepository
                            .findFirstByUserIdAndStatusOrderByCreatedAtDesc(
                                    user.getId(), "ACTIVE");

            if (winning.isPresent()) {
                result[0] = winning.get();
            } else {
                throw ex;
            }
        }

        if (result[0] == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Unable to create or recover checkout session");
        }

        return buildResponse(
                result[0], authorizationHeader, authenticatedEmail);
    }

    private CheckoutSession createNewSession(
            Long userId,
            String authorizationHeader,
            CreateOrderRequest request) {

        Order order = orderService.placeOrder(
                userId, authorizationHeader, request);

        LocalDateTime now = LocalDateTime.now();

        CheckoutSession session = new CheckoutSession();
        session.setUserId(userId);
        session.setOrderId(order.getId());
        session.setStatus("ACTIVE");
        session.setExpiresAt(now.plusHours(sessionTtlHours));
        session.setLastActivityAt(now);
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        session.setPaymentStartInProgress(false);

        return checkoutSessionRepository.saveAndFlush(session);
    }

    private void abandonOrExpireLocked(
            CheckoutSession session,
            String sessionStatus) {

        session.setStatus(sessionStatus);
        session.setUpdatedAt(LocalDateTime.now());
        session.setLastActivityAt(LocalDateTime.now());

        checkoutSessionRepository.saveAndFlush(session);

        Order order = orderRepository
                .findByIdForUpdate(session.getOrderId())
                .orElse(null);

        if (order != null
                && "PENDING_PAYMENT".equals(order.getStatus())) {

            order.setStatus(sessionStatus);
            orderRepository.save(order);
        }
    }

    private boolean cartMatchesOrder(
            CreateOrderRequest request,
            Order order) {

        Map<Long, Integer> requestedQuantities = new HashMap<>();

        for (CreateOrderItemRequest item : request.getItems()) {
            requestedQuantities.merge(
                    item.getProductId(),
                    item.getQuantity(),
                    Integer::sum);
        }

        Map<Long, Integer> existingQuantities = new HashMap<>();

        for (var item : order.getItems()) {
            existingQuantities.merge(
                    item.getProductId(),
                    item.getQuantity(),
                    Integer::sum);
        }

        return requestedQuantities.equals(existingQuantities);
    }

    private void validateCartRequest(CreateOrderRequest request) {

        if (request == null
                || request.getItems() == null
                || request.getItems().isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Cart items are required");
        }
    }

    public CheckoutSessionResponse getActive(
            String authenticatedEmail,
            String authorizationHeader) {

        UserResponse user = userClient.getUserByEmail(
                authenticatedEmail, authorizationHeader);

        Optional<CheckoutSession> existing =
                checkoutSessionRepository
                        .findFirstByUserIdAndStatusOrderByCreatedAtDesc(
                                user.getId(), "ACTIVE");

        if (existing.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "No active checkout session");
        }

        CheckoutSession session = existing.get();

        if (session.getExpiresAt().isBefore(LocalDateTime.now())) {

            LatestPaymentResponse latest = getLatestPayment(
                    session.getOrderId(),
                    authorizationHeader,
                    authenticatedEmail);

            if (!isUnresolved(latest)
                    && !"SUCCESS".equals(latestStatus(latest))) {

                expireSession(session.getId(), user.getId(), latest);

                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "No active checkout session");
            }
        }

        return buildResponse(
                session, authorizationHeader, authenticatedEmail);
    }

    public CheckoutSessionResponse getById(
            UUID sessionId,
            String authenticatedEmail,
            String authorizationHeader) {

        UserResponse user = userClient.getUserByEmail(
                authenticatedEmail, authorizationHeader);

        CheckoutSession session =
                checkoutSessionRepository
                        .findByIdAndUserId(sessionId, user.getId())
                        .orElseThrow(() -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Checkout session not found"));

        return buildResponse(
                session, authorizationHeader, authenticatedEmail);
    }

    public CheckoutSessionResponse abandon(
            UUID sessionId,
            String authenticatedEmail,
            String authorizationHeader) {

        UserResponse user = userClient.getUserByEmail(
                authenticatedEmail, authorizationHeader);

        CheckoutSession existing =
                checkoutSessionRepository
                        .findByIdAndUserId(sessionId, user.getId())
                        .orElseThrow(() -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Checkout session not found"));

        LatestPaymentResponse latest = getLatestPayment(
                existing.getOrderId(),
                authorizationHeader,
                authenticatedEmail);

        if (isUnresolved(latest)
                || "SUCCESS".equals(latestStatus(latest))) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Checkout session has an unresolved or successful payment");
        }

        CheckoutSession session = transactionTemplate.execute(status -> {

            CheckoutSession owned =
                    checkoutSessionRepository
                            .findByIdForUpdate(sessionId)
                            .orElseThrow(() -> new ResponseStatusException(
                                    HttpStatus.NOT_FOUND,
                                    "Checkout session not found"));

            if (!owned.getUserId().equals(user.getId())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Checkout session access denied");
            }

            if (!"ACTIVE".equals(owned.getStatus())
                    || owned.isPaymentStartInProgress()) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Checkout session cannot be abandoned");
            }

            abandonOrExpireLocked(owned, "ABANDONED");
            return owned;
        });

        return buildResponse(
                session, authorizationHeader, authenticatedEmail);
    }

    public void beginPaymentStart(
            Long orderId,
            String authenticatedEmail,
            String authorizationHeader) {

        UserResponse user = userClient.getUserByEmail(
                authenticatedEmail, authorizationHeader);

        transactionTemplate.executeWithoutResult(status -> {

            CheckoutSession session =
                    checkoutSessionRepository
                            .findByOrderIdForUpdate(orderId)
                            .orElseThrow(() -> new ResponseStatusException(
                                    HttpStatus.NOT_FOUND,
                                    "Checkout session not found"));

            if (!session.getUserId().equals(user.getId())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Checkout session access denied");
            }

            Order order = orderRepository.findById(orderId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Order not found"));

            if (!"ACTIVE".equals(session.getStatus())
                    || !"PENDING_PAYMENT".equals(order.getStatus())
                    || session.isPaymentStartInProgress()
                    || session.getExpiresAt().isBefore(LocalDateTime.now())) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Checkout session is not eligible for payment");
            }

            session.setPaymentStartInProgress(true);
            session.setPaymentStartStartedAt(LocalDateTime.now());
            session.setLastActivityAt(LocalDateTime.now());

            checkoutSessionRepository.saveAndFlush(session);
        });
    }

    /**
     * Called by Payment Service after its persistence operation.
     *
     * The Payment Service is queried before opening the Order Service
     * transaction. If an attempt exists, the ORDER_CREATED outbox
     * record is created in the same transaction as clearing the flag.
     */
    public void finishPaymentStart(
            Long orderId,
            String authenticatedEmail,
            String authorizationHeader) {

        UserResponse user = userClient.getUserByEmail(
                authenticatedEmail, authorizationHeader);

        LatestPaymentResponse latest = getLatestPayment(
                orderId, authorizationHeader, authenticatedEmail);

        transactionTemplate.executeWithoutResult(status -> {

            CheckoutSession session =
                    checkoutSessionRepository
                            .findByOrderIdForUpdate(orderId)
                            .orElseThrow(() -> new ResponseStatusException(
                                    HttpStatus.NOT_FOUND,
                                    "Checkout session not found"));

            if (!session.getUserId().equals(user.getId())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Checkout session access denied");
            }

            // A persisted attempt exists, regardless of whether its
            // status is INITIATED, FAILED, PROCESSING, UNKNOWN or SUCCESS.
            // The deterministic event ID prevents duplicate outbox rows.
            if (latest != null) {
                orderService.publishOrderCreated(orderId);
            }

            if (session.isPaymentStartInProgress()) {
                session.setPaymentStartInProgress(false);
                session.setPaymentStartStartedAt(null);
                session.setLastActivityAt(LocalDateTime.now());

                checkoutSessionRepository.saveAndFlush(session);
            }
        });
    }

    private void expireSession(
            UUID sessionId,
            Long userId,
            LatestPaymentResponse latest) {

        transactionTemplate.executeWithoutResult(status -> {

            CheckoutSession session =
                    checkoutSessionRepository
                            .findByIdForUpdate(sessionId)
                            .orElse(null);

            if (session == null
                    || !session.getUserId().equals(userId)) {
                return;
            }

            if (!"ACTIVE".equals(session.getStatus())
                    || session.isPaymentStartInProgress()
                    || isUnresolved(latest)
                    || "SUCCESS".equals(latestStatus(latest))
                    || session.getExpiresAt().isAfter(LocalDateTime.now())) {
                return;
            }

            abandonOrExpireLocked(session, "EXPIRED");
        });
    }

    private void acquireUserLock(Long userId) {

        jdbcTemplate.execute((Connection connection) -> {

            try (PreparedStatement statement =
                         connection.prepareStatement(
                                 "SELECT pg_advisory_xact_lock(?)")) {

                statement.setLong(1, userId);
                statement.execute();
            }

            return null;
        });
    }

    private CheckoutSessionResponse buildResponse(
            CheckoutSession session,
            String authorizationHeader,
            String authenticatedEmail) {

        Order order = orderRepository
                .findWithItemsById(session.getOrderId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Order not found"));

        var items = order.getItems()
                .stream()
                .map(item -> new OrderItemSummaryResponse(
                        item.getProductId(),
                        item.getProductName(),
                        item.getUnitPrice(),
                        item.getQuantity(),
                        item.getSubtotal()))
                .toList();

        OrderSummaryResponse orderResponse =
                new OrderSummaryResponse(
                        order.getId(),
                        order.getUserId(),
                        order.getTotalAmount(),
                        order.getStatus(),
                        items);

        LatestPaymentResponse latest = getLatestPayment(
                order.getId(),
                authorizationHeader,
                authenticatedEmail);

        return new CheckoutSessionResponse(
                session.getId(),
                session.getOrderId(),
                session.getStatus(),
                session.getExpiresAt(),
                session.getLastActivityAt(),
                orderResponse,
                latest);
    }

    private boolean isUnresolved(LatestPaymentResponse latest) {

        if (latest == null) {
            return false;
        }

        return "INITIATED".equals(latest.getStatus())
                || "PROCESSING".equals(latest.getStatus())
                || "UNKNOWN".equals(latest.getStatus());
    }

    private String latestStatus(LatestPaymentResponse latest) {
        return latest == null ? null : latest.getStatus();
    }

    private LatestPaymentResponse getLatestPayment(
            Long orderId,
            String authorizationHeader,
            String authenticatedEmail) {

        try {
            return paymentClient.getLatestPayment(
                    orderId, authorizationHeader, authenticatedEmail);

        } catch (PaymentClient.PaymentServiceUnauthorizedException ex) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Payment Service authentication failed");

        } catch (PaymentClient.PaymentServiceForbiddenException ex) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Payment Service access denied");

        } catch (PaymentClient.PaymentServiceUnavailableException ex) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment Service unavailable");

        } catch (org.springframework.web.client.RestClientException ex) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment Service unavailable");
        }
    }
}
