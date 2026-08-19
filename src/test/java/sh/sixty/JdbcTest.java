package sh.sixty;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import javax.sql.DataSource;
import java.sql.*;
import java.util.concurrent.CopyOnWriteArrayList;
import static org.junit.jupiter.api.Assertions.*;
class JdbcTest {
 private Sixty.Agent agent;private final CopyOnWriteArrayList<String> payloads=new CopyOnWriteArrayList<>();private DataSource source;
 @BeforeEach void start()throws Exception{Sixty.Config c=new Sixty.Config();c.apiKey="test";c.flushInterval=java.time.Duration.ofHours(1);c.transport=(u,h,b)->{payloads.add(b);return 202;};agent=Sixty.init(c);JdbcDataSource raw=new JdbcDataSource();raw.setURL("jdbc:h2:mem:test"+System.nanoTime()+";DB_CLOSE_DELAY=-1");source=Jdbc.wrap(raw);try(Connection db=source.getConnection();Statement s=db.createStatement()){s.execute("create table orders(id int, email varchar)");}}
 @AfterEach void stop(){agent.close();}
 @Test void countsRowsWithoutReadingBoundValues()throws Exception{try(Sixty.Scope parent=Sixty.start("orders.find");Connection db=source.getConnection();PreparedStatement q=db.prepareStatement("select * from orders where email = ?")){q.setString(1,"alice@example.com");try(ResultSet rows=q.executeQuery()){while(rows.next()){} }}agent.flush();String body=payloads.get(0);assertTrue(body.contains("select * from orders where email = ?"));assertFalse(body.contains("alice@example.com"));}
}
