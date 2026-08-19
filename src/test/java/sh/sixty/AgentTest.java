package sh.sixty;

import org.junit.jupiter.api.*;
import java.net.URI;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class AgentTest {
  private Sixty.Agent agent; private final List<String> payloads=new CopyOnWriteArrayList<>();
  @BeforeEach void start(){Sixty.Config c=new Sixty.Config();c.apiKey="test";c.service="java-test";c.flushInterval=java.time.Duration.ofHours(1);c.transport=(u,h,b)->{payloads.add(b);return 202;};agent=Sixty.init(c);}
  @AfterEach void stop(){agent.close();}
  @Test void aggregatesAndAttributesDatabaseWork(){
    for(int i=0;i<5;i++)try(Sixty.Scope parent=Sixty.start("orders.list")){try(Sixty.Scope query=Sixty.start(Sixty.Kind.DB,"select:orders","select * from orders where user_id = ?").rows(30)){} }
    agent.flush();String body=payloads.get(0);assertTrue(body.contains("function\\u0001orders.list"));assertTrue(body.contains("dbCallsSum\":5"));assertTrue(body.contains("rowsSum\":150"));assertTrue(body.contains("parentKey"));assertTrue(body.contains("childKey"));assertFalse(body.contains("alice@example.com"));
  }
  @Test void contextIsIsolatedAcrossThreads() throws Exception {ExecutorService pool=Executors.newFixedThreadPool(8);List<Future<?>> work=new ArrayList<>();for(int i=0;i<500;i++)work.add(pool.submit(()->{try(Sixty.Scope ignored=Sixty.start("parallel")) {}}));for(Future<?> f:work)f.get();pool.shutdown();agent.flush();assertTrue(payloads.get(0).contains("\"count\":500"));}
  @Test void capturedContextAttributesExecutorWork() throws Exception {ExecutorService pool=Executors.newFixedThreadPool(4);try(Sixty.Scope parent=Sixty.start("fanout")){Sixty.Context context=Sixty.captureContext();List<Future<?>> futures=new ArrayList<>();for(int i=0;i<20;i++)futures.add(pool.submit(context.wrap(()->{try(Sixty.Scope query=Sixty.start(Sixty.Kind.DB,"select:orders","select * from orders").rows(2)) {}})));for(Future<?> future:futures)future.get();}pool.shutdown();agent.flush();String body=payloads.get(0);assertTrue(body.contains("dbCallsSum\":20"));assertTrue(body.contains("rowsSum\":40"));}
  @Test void collectorFailureNeverEscapesApplicationCode(){agent.close();Sixty.Config c=new Sixty.Config();c.apiKey="test";c.flushInterval=java.time.Duration.ofHours(1);c.onWarn=x->{};c.transport=(u,h,b)->{throw new java.net.SocketTimeoutException();};agent=Sixty.init(c);try(Sixty.Scope ignored=Sixty.start("still-runs")){}assertDoesNotThrow(agent::flush);}
  @Test void inactiveAgentIsARealNoop(){agent.close();Sixty.Config c=new Sixty.Config();c.apiKey="";c.onWarn=x->{};agent=Sixty.init(c);assertFalse(Sixty.active());assertDoesNotThrow(()->Sixty.trace("x",()->{}));}
  @Test void traceRecordsAndRethrowsApplicationErrors(){assertThrows(IllegalStateException.class,()->Sixty.trace("fails",()->{throw new IllegalStateException("email alice@example.com token=secret-value");}));agent.flush();String body=payloads.get(0);assertTrue(body.contains("\"errors\":1"));assertFalse(body.contains("alice@example.com"));assertFalse(body.contains("secret-value"));}
}
