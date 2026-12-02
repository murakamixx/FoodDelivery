package by.example.fooddelivery.model;

import java.math.BigDecimal;

public record OrderReceipt(BigDecimal subtotal, BigDecimal deliveryFee, BigDecimal discount) {
    public BigDecimal total() {
        return subtotal.add(deliveryFee).subtract(discount);
    }
}
