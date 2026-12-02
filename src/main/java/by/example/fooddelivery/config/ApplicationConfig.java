package by.example.fooddelivery.config;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Set;

public record ApplicationConfig(String environment, BigDecimal minimumOrderAmount, BigDecimal deliveryFee) {
    private static final Set<String> ENVIRONMENTS = Set.of("dev", "test");

    public static ApplicationConfig load() {
        String file = System.getProperty("app.config");
        if (file == null) {
            file = System.getenv("APP_CONFIG");
        }
        if (file == null) {
            String environment = System.getenv().getOrDefault("APP_ENV", "dev");
            validateEnvironment(environment);
            file = "config/" + environment + ".properties";
        }
        if (file.isBlank()) {
            throw new IllegalArgumentException("Configuration path is empty");
        }
        try {
            return load(Path.of(file));
        } catch (InvalidPathException exception) {
            throw new IllegalArgumentException("Invalid configuration path");
        }
    }

    public static ApplicationConfig load(Path file) {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            properties.load(reader);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Cannot read configuration file: " + file);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invalid .properties syntax in configuration file: " + file);
        }

        String environment = required(properties, "app.environment");
        validateEnvironment(environment);
        BigDecimal minimum = readAmount(properties, "order.minimum.amount");
        if (minimum.signum() <= 0) {
            throw new IllegalArgumentException("order.minimum.amount must be greater than zero");
        }
        BigDecimal fee = readAmount(properties, "delivery.fee");
        if (fee.signum() < 0) {
            throw new IllegalArgumentException("delivery.fee must be non-negative");
        }
        return new ApplicationConfig(environment, minimum, fee);
    }

    private static void validateEnvironment(String environment) {
        if (!ENVIRONMENTS.contains(environment)) {
            throw new IllegalArgumentException("Unsupported environment. Use dev or test");
        }
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required setting: " + key);
        }
        return value.strip();
    }

    private static BigDecimal readAmount(Properties properties, String key) {
        String value = required(properties, key);
        if (!value.matches("-?[0-9]{1,9}(\\.[0-9]{1,2})?")) {
            throw new IllegalArgumentException(key + " must be a decimal amount with up to two fractional digits");
        }
        return new BigDecimal(value).setScale(2);
    }
}
