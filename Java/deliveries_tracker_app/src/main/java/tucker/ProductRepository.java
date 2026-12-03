package tucker;
import java.util.List;

public interface ProductRepository {
    List<Product> findActiveProducts();
}
