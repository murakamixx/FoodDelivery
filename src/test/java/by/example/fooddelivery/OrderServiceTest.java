package by.example.fooddelivery;

import by.example.fooddelivery.model.Customer;
import by.example.fooddelivery.model.Dish;
import by.example.fooddelivery.model.Order;
import by.example.fooddelivery.model.OrderReceipt;
import by.example.fooddelivery.monitoring.DeliveryMetrics;
import by.example.fooddelivery.repository.InMemoryOrderRepository;
import by.example.fooddelivery.repository.OrderRepository;
import by.example.fooddelivery.service.OrderService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.Optional;

class OrderServiceTest {
    private final Customer customer = new Customer(1, "Тестовый клиент", "Тестовый адрес");

    @Test
    void calculatesCheckoutAndAppliesAdminPromoToFoodOnly() {
        OrderRepository repository = new InMemoryOrderRepository();
        String promoCode = java.util.UUID.randomUUID().toString();
        var registry = new SimpleMeterRegistry();
        try {
            OrderService service = new OrderService(repository, new BigDecimal("20.00"), new BigDecimal("3.00"),
                    new DeliveryMetrics(registry), promoCode);
            Order order = service.createOrder(6, customer);
            service.addDish(order, new Dish(1, "Pizza", new BigDecimal("25.00")));
            assertThrows(IllegalArgumentException.class, () -> service.checkoutWithAdminPromo(order, ""));
            assertTrue(repository.findById(6).isEmpty());

            OrderReceipt receipt = service.checkoutWithAdminPromo(order, promoCode);
            assertEquals(new BigDecimal("2.50"), receipt.discount());
            assertEquals(new BigDecimal("25.50"), receipt.total());
            assertTrue(repository.findById(6).isPresent());
        } finally {
            registry.close();
        }
    }

    @Test
    void shouldFailOnlyWhenTheJenkinsTestFailureExperimentIsEnabled() {
        assertFalse(Boolean.getBoolean("lab.fail.test"), "Intentional JUnit failure for the Jenkins demonstration");
    }

    @Test
    void shouldPlaceOrderWhenAmountIsEnough() {
        OrderRepository repository = new InMemoryOrderRepository();
        OrderService service = new OrderService(repository, new BigDecimal("20.00"));
        Order order = service.createOrder(1, customer);
        service.addDish(order, new Dish(1, "Пицца", new BigDecimal("25.00")));

        assertDoesNotThrow(() -> service.placeOrder(order));
        assertTrue(repository.findById(1).isPresent());
    }

    @Test
    void shouldRejectOrderWhenAmountIsBelowMinimum() {
        OrderRepository repository = new InMemoryOrderRepository();
        OrderService service = new OrderService(repository, new BigDecimal("20.00"));
        Order order = service.createOrder(2, customer);
        service.addDish(order, new Dish(1, "Пицца", new BigDecimal("15.00")));

        assertThrows(IllegalStateException.class, () -> service.placeOrder(order));
        assertTrue(repository.findById(2).isEmpty());
    }

    @Test
    void shouldPlaceOrderWhenAmountEqualsMinimum() {
        OrderRepository repository = new InMemoryOrderRepository();
        OrderService service = new OrderService(repository, new BigDecimal("20.00"));
        Order order = service.createOrder(3, customer);
        service.addDish(order, new Dish(1, "Пицца", new BigDecimal("20.00")));

        assertDoesNotThrow(() -> service.placeOrder(order));
        assertEquals(new BigDecimal("20.00"), order.getTotalAmount());
    }

    @Test
    void shouldCalculateTotalWhenMultipleDishesAreAdded() {
        OrderRepository repository = new InMemoryOrderRepository();
        OrderService service =
                new OrderService(repository, new BigDecimal("20.00"));

        Order order = service.createOrder(4, customer);

        service.addDish(order,
                new Dish(1, "Пицца", new BigDecimal("25.00")));
        service.addDish(order,
                new Dish(2, "Салат", new BigDecimal("10.00")));

        assertEquals(2, order.getDishes().size());
        assertEquals(
                new BigDecimal("35.00"),
                order.getTotalAmount()
        );

    }
    @Test
    void shouldReportRepositoryFailure() {
        OrderRepository repository = new OrderRepository() {
            @Override
            public void save(Order order) {
                throw new IllegalStateException("Storage unavailable");
            }

            @Override
            public Optional<Order> findById(int id) {
                return Optional.empty();
            }
        };

        OrderService service =
                new OrderService(repository, new BigDecimal("20.00"));
        Order order = service.createOrder(5, customer);
        service.addDish(order, new Dish(1, "Пицца", new BigDecimal("25.00")));

        IllegalStateException exception =
                assertThrows(IllegalStateException.class, () -> service.placeOrder(order));

        assertEquals("Storage unavailable", exception.getMessage());
    }
}
