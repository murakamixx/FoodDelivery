package by.example.fooddelivery;

import by.example.fooddelivery.config.ApplicationConfig;
import by.example.fooddelivery.model.Customer;
import by.example.fooddelivery.model.Dish;
import by.example.fooddelivery.model.Order;
import by.example.fooddelivery.model.OrderReceipt;
import by.example.fooddelivery.monitoring.DeliveryMetrics;
import by.example.fooddelivery.repository.InMemoryOrderRepository;
import by.example.fooddelivery.service.OrderService;
import by.example.fooddelivery.service.OrderService.MinimumOrderException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class DeliveryDemo {
    private static final Logger LOGGER = LoggerFactory.getLogger(DeliveryDemo.class);
    private static final BigDecimal CENT = new BigDecimal("0.01");
    private static final BigDecimal SAMPLE_AMOUNT = new BigDecimal("25.00");
    private static final Customer CUSTOMER = new Customer(1, "Demo customer", "Demo delivery address");
    private static final String DEMO_REVISION = "revision-2";

    private DeliveryDemo() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 1 && "--interactive".equals(args[0])) {
            App.main(new String[0]);
            return;
        }
        int exitCode = run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    private static int run(String[] args) {
        String mode = args.length == 0 ? "--verify" : args[0];
        if (args.length > 2 || !(mode.equals("--verify") || mode.equals("--check-config")
                || mode.equals("--admin-promo"))) {
            LOGGER.error("Usage: [--verify | --check-config | --admin-promo] [dev | test], or --interactive");
            return 2;
        }

        ApplicationConfig config;
        try {
            config = ApplicationConfig.load();
            if (args.length == 2 && !config.environment().equals(args[1])) {
                throw new IllegalArgumentException("Configuration environment differs from the requested environment");
            }
        } catch (IllegalArgumentException exception) {
            LOGGER.error("Configuration error: {}", exception.getMessage());
            return 2;
        }
        LOGGER.info("CONFIG_OK environment={} minimum={} delivery={}",
                config.environment(), config.minimumOrderAmount(), config.deliveryFee());
        if (mode.equals("--check-config")) {
            return 0;
        }

        String promoCode = mode.equals("--admin-promo") ? System.getenv("ADMIN_PROMO_TOKEN") : null;
        if (mode.equals("--admin-promo") && (promoCode == null || promoCode.isBlank())) {
            LOGGER.error("ADMIN_PROMO_TOKEN is required for the administrative promo demo");
            return 2;
        }

        var repository = new InMemoryOrderRepository();
        var registry = new SimpleMeterRegistry();
        try {
            LOGGER.info("DEMO_VERSION {}", DEMO_REVISION);
            var service = new OrderService(repository, config.minimumOrderAmount(), config.deliveryFee(),
                    new DeliveryMetrics(registry), promoCode);
            if (mode.equals("--admin-promo")) {
                verifyPromo(config, repository, service, promoCode);
            } else {
                verifyOrders(config, repository, service);
            }
            return 0;
        } catch (RuntimeException exception) {
            LOGGER.error("Demo verification failed: {}", exception.getMessage());
            return 3;
        } finally {
            registry.close();
        }
    }

    private static void verifyOrders(ApplicationConfig config, InMemoryOrderRepository repository,
            OrderService service) {
        BigDecimal minimum = config.minimumOrderAmount();
        verifyAccepted(repository, service, 1, minimum, config.deliveryFee());
        verifyRejected(repository, service, 2, minimum.subtract(CENT));
        if (SAMPLE_AMOUNT.compareTo(minimum) >= 0) {
            verifyAccepted(repository, service, 3, SAMPLE_AMOUNT, config.deliveryFee());
        } else {
            verifyRejected(repository, service, 3, SAMPLE_AMOUNT);
        }
        LOGGER.info("SMOKE_OK environment={}", config.environment());
    }

    private static void verifyAccepted(InMemoryOrderRepository repository, OrderService service, int id,
            BigDecimal amount, BigDecimal deliveryFee) {
        Order order = demoOrder(service, id, amount);
        OrderReceipt receipt = service.checkout(order);
        require(repository.findById(id).filter(saved -> saved == order).isPresent(), "Accepted order was not saved");
        require(receipt.subtotal().compareTo(amount) == 0
                && receipt.deliveryFee().compareTo(deliveryFee) == 0
                && receipt.total().compareTo(amount.add(deliveryFee)) == 0,
                "Unexpected receipt amount");
        LOGGER.info("ORDER_ACCEPTED subtotal={} delivery={} total={}", amount, deliveryFee, receipt.total());
    }

    private static void verifyRejected(InMemoryOrderRepository repository, OrderService service, int id,
            BigDecimal amount) {
        try {
            service.checkout(demoOrder(service, id, amount));
        } catch (MinimumOrderException exception) {
            require(repository.findById(id).isEmpty(), "Rejected order was saved");
            LOGGER.info("ORDER_REJECTED subtotal={} reason=minimum", amount);
            return;
        }
        throw new IllegalStateException("Order below the configured minimum was accepted");
    }

    private static void verifyPromo(ApplicationConfig config, InMemoryOrderRepository repository,
            OrderService service, String promoCode) {
        BigDecimal subtotal = config.minimumOrderAmount().max(SAMPLE_AMOUNT);
        BigDecimal discount = subtotal.divide(BigDecimal.TEN).setScale(2, RoundingMode.HALF_UP);
        Order order = demoOrder(service, 4, subtotal);
        OrderReceipt receipt = service.checkoutWithAdminPromo(order, promoCode);
        require(receipt.discount().compareTo(discount) == 0
                && receipt.total().compareTo(subtotal.add(config.deliveryFee()).subtract(discount)) == 0,
                "Administrative promo produced an incorrect receipt");
        require(repository.findById(order.getId()).isPresent(), "Order with promo was not saved");
        LOGGER.info("ADMIN_PROMO_APPLIED discount={} total={}", receipt.discount(), receipt.total());
    }

    private static Order demoOrder(OrderService service, int id, BigDecimal subtotal) {
        Order order = service.createOrder(id, CUSTOMER);
        service.addDish(order, new Dish(id, "Demo basket", subtotal));
        return order;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
