package tucker;
import java.math.BigDecimal;
import java.util.List;

public interface ProductEditor {
    //find all products
    List<ProductRow> findAllProducts();
    //adds a product as active, active is default
    ProductRow addProduct(String name,BigDecimal unitPrice);
    //change anything about a product
    void updateProduct(long id, String name, BigDecimal unitPrice, boolean active);
    //permanently remove a product from the table
    void deleteProduct(long id);
}
