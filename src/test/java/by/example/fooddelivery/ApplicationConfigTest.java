package by.example.fooddelivery;

import by.example.fooddelivery.config.ApplicationConfig;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApplicationConfigTest {
    @TempDir
    Path tempDirectory;

    @ParameterizedTest
    @CsvSource({"dev, 20.00, 3.00", "test, 35.00, 7.00"})
    void loadsEnvironmentFiles(String environment, String minimum, String fee) {
        ApplicationConfig config = ApplicationConfig.load(Path.of("config", environment + ".properties"));
        assertEquals(environment, config.environment());
        assertEquals(new BigDecimal(minimum), config.minimumOrderAmount());
        assertEquals(new BigDecimal(fee), config.deliveryFee());
    }

    @ParameterizedTest
    @CsvSource({
        "test, abc, 3.00, 'order.minimum.amount must be a decimal amount'",
        "test, 20.00, -1.00, 'delivery.fee must be non-negative'",
        "test, 0, 3.00, 'order.minimum.amount must be greater than zero'",
        "test, 20.00, 1.234, 'delivery.fee must be a decimal amount'",
        "test, 20.00, '', 'Missing required setting: delivery.fee'",
        "production, 20.00, 3.00, 'Unsupported environment'"
    })
    void rejectsInvalidSettings(String environment, String minimum, String fee, String message) throws IOException {
        Path path = tempDirectory.resolve("invalid.properties");
        Files.writeString(path, "app.environment=" + environment + "\norder.minimum.amount=" + minimum
                + "\ndelivery.fee=" + fee + "\n");
        assertConfigError(path, message);
    }

    @Test
    void rejectsMissingRequiredSetting() throws IOException {
        Path path = tempDirectory.resolve("missing-minimum.properties");
        Files.writeString(path, "app.environment=dev\ndelivery.fee=3.00\n");
        assertConfigError(path, "Missing required setting: order.minimum.amount");
    }

    @Test
    void rejectsMissingFile() {
        assertConfigError(tempDirectory.resolve("missing.properties"), "Cannot read configuration file");
    }

    private static void assertConfigError(Path path, String message) {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> ApplicationConfig.load(path));
        assertTrue(exception.getMessage().contains(message), exception.getMessage());
    }
}
