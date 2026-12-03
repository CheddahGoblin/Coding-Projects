package tucker;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

public final class ProductValidator {
    public static final int MAX_NAME_LEN = 100;
    public static final BigDecimal MAX_PRICE = new BigDecimal("99999999.99");//max for numeric(10,2)

    private ProductValidator(){}
    //returns the trimmed name or throws an error
    public static String cleanName(String name){
        String n = name == null ? "" : name.trim().replaceAll("\\s+"," ");
        if(n.isEmpty()) throw new IllegalArgumentException("Enter a product name.");
        if(n.length() > MAX_NAME_LEN){
            throw new IllegalArgumentException("The product name can be at most " + MAX_NAME_LEN + " characters.");
        }
        return n;
    }

    //turn text into two decimal number or throw error if empty,negative,not a number, or too big
    public static BigDecimal parsePrice(String text){
        String t = text == null ? "" : text.trim().replace("$","").replace(",","");
        if(t.isEmpty()) throw new IllegalArgumentException("Enter a price.");
        BigDecimal value;
        try{
            value = new BigDecimal(t);
        }catch (NumberFormatException e){
            throw new IllegalArgumentException("\"" + text.trim() + "\" is not a valid price. Use a number.");
        }
        if(value.signum() < 0) throw new IllegalArgumentException("the price cannot be negative");
        value = value.setScale(2, RoundingMode.HALF_UP);
        if(value.compareTo(MAX_PRICE) > 0) throw new IllegalArgumentException("Price is too large");
        return value;
    }
    public static boolean isDuplicate(List<ProductRow> existing, long ownId, String name){
        return existing.stream().anyMatch(p -> p.id() != ownId && p.name().equalsIgnoreCase(name));
    }
}
