package tucker;
import java.math.BigDecimal;
import java.math.RoundingMode;

public record Product(String name, BigDecimal unitPrice) {
    public Product{
        name = name == null ? "" : name.trim();
    }

    public String priceText(){
        if(unitPrice == null || unitPrice.signum() <= 0) return "";
        return "$" + unitPrice.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
    
}
