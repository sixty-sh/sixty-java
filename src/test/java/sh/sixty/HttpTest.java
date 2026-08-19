package sh.sixty;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class HttpTest {
 @Test void templatesIdentifiersBeforeTheyCanLeave(){assertEquals("/users/:id/orders/:id",Http.templatePath("/users/49382/orders/alice@example.com"));assertEquals("/health",Http.templatePath("/health"));}
}
