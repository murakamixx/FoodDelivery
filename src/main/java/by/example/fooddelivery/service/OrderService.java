package by.example.fooddelivery.service;

import by.example.fooddelivery.model.Customer;
import by.example.fooddelivery.model.Dish;
import by.example.fooddelivery.model.Order;
import by.example.fooddelivery.model.OrderReceipt;
import by.example.fooddelivery.monitoring.DeliveryMetrics;
import by.example.fooddelivery.repository.OrderRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class OrderService {
    private static final Logger LOGGER =
            LoggerFactory.getLogger(OrderService.class);
    private static final BigDecimal ADMIN_DISCOUNT_RATE = new BigDecimal("0.10");

    private final OrderRepository orderRepository;
    private final BigDecimal minimumOrderAmount;
    private final BigDecimal deliveryFee;
    private final DeliveryMetrics metrics;
    private final String adminPromoCode;

    public OrderService(OrderRepository orderRepository, BigDecimal minimumOrderAmount) {
        this(
                orderRepository,
                minimumOrderAmount,
                new DeliveryMetrics(new SimpleMeterRegistry()));
    }

    public OrderService(
            OrderRepository orderRepository,
            BigDecimal minimumOrderAmount,
            DeliveryMetrics metrics) {
        this(orderRepository, minimumOrderAmount, BigDecimal.ZERO, metrics, null);
    }

    public OrderService(
            OrderRepository orderRepository,
            BigDecimal minimumOrderAmount,
            BigDecimal deliveryFee,
            DeliveryMetrics metrics,
            String adminPromoCode) {
        this.orderRepository = orderRepository;
        this.minimumOrderAmount = minimumOrderAmount;
        this.deliveryFee = deliveryFee;
        this.metrics = metrics;
        this.adminPromoCode = adminPromoCode;
    }

    public Order createOrder(int id, Customer customer) {
        return new Order(id, customer);
    }

    public void addDish(Order order, Dish dish) {
        order.addDish(dish);
    }

    public void placeOrder(Order order) {
        checkout(order);
    }

    public OrderReceipt checkout(Order order) {
        return checkout(order, BigDecimal.ZERO);
    }

    public OrderReceipt checkoutWithAdminPromo(Order order, String submittedCode) {
        if (adminPromoCode == null || adminPromoCode.isBlank() || submittedCode == null
                || !MessageDigest.isEqual(adminPromoCode.getBytes(StandardCharsets.UTF_8),
                        submittedCode.getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Administrative promo code rejected");
        }
        BigDecimal discount = order.getTotalAmount().multiply(ADMIN_DISCOUNT_RATE).setScale(2, RoundingMode.HALF_UP);
        return checkout(order, discount);
    }

    private OrderReceipt checkout(Order order, BigDecimal discount) {
        metrics.operationStarted();
        LOGGER.info("Delivery order received: orderId={}", order.getId());

        BigDecimal subtotal = order.getTotalAmount();
        if (subtotal.compareTo(minimumOrderAmount) < 0) {
            metrics.operationFailed();
            LOGGER.warn(
                    "Delivery rejected: orderId={}, total={}, minimum={}",
                    order.getId(), subtotal, minimumOrderAmount);
            throw new MinimumOrderException(
                    "Минимальная сумма заказа: " + minimumOrderAmount);
        }

        try {
            orderRepository.save(order);
        } catch (RuntimeException exception) {
            metrics.operationFailed();
            LOGGER.error(
                    "Delivery processing failed: orderId={}",
                    order.getId(), exception);
            throw exception;
        }

        metrics.operationSucceeded();
        OrderReceipt receipt = new OrderReceipt(subtotal, deliveryFee, discount);
        LOGGER.info("Delivery successfully placed: orderId={}, subtotal={}, delivery={}, total={}",
                order.getId(), subtotal, deliveryFee, receipt.total());
        return receipt;
    }

    public static class MinimumOrderException extends IllegalStateException {
        private MinimumOrderException(String message) {
            super(message);
        }
    }
}
