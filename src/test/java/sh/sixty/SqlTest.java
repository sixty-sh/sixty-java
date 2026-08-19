package sh.sixty;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SqlTest {
 @Test void removesValuesAndCollapsesCardinality(){String sql=Sql.normalize("SELECT * FROM users WHERE email='alice@example.com' AND id=93822 AND role IN ('admin','owner') -- secret");assertEquals("SELECT * FROM users WHERE email=? AND id=? AND role in(?)",sql);assertFalse(sql.contains("alice"));assertEquals("select:users",Sql.operation(sql));}
 @Test void keepsSchemaIdentifiers(){assertEquals("select * from \"OrderItems\" where sku=?",Sql.normalize("select * from \"OrderItems\" where sku='A-19'"));}
}
