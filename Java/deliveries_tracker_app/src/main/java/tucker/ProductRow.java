package tucker;
import java.math.BigDecimal;
import java.math.RoundingMode;

public record ProductRow(long id, String name, BigDecimal unitPrice, boolean active) {
    public String priceText(){
        return unitPrice == null ? "0.00" : unitPrice.setScale(2,RoundingMode.HALF_UP).toPlainString();
    }
}
