package sh.sixty;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
class PerformanceTest {
 private Sixty.Agent agent;
 @BeforeEach void start(){Sixty.Config c=new Sixty.Config();c.apiKey="test";c.flushInterval=java.time.Duration.ofHours(1);c.transport=(u,h,b)->202;agent=Sixty.init(c);}
 @AfterEach void stop(){agent.close();}
 @Test void activeSpanHasAGenerousRegressionBudget(){for(int i=0;i<20_000;i++)try(Sixty.Scope ignored=Sixty.start("warm")){}long start=System.nanoTime();for(int i=0;i<100_000;i++)try(Sixty.Scope ignored=Sixty.start("bench")){}double ns=(System.nanoTime()-start)/100_000d;assertTrue(ns<100_000,"active span cost "+ns+"ns; budget 100000ns");}
}
