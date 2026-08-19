package sh.sixty;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

public final class Sixty {
  public enum Kind { HTTP("http"), FUNCTION("function"), DB("db"); final String wire; Kind(String wire){this.wire=wire;} }
  public interface Transport { int send(URI uri, Map<String,String> headers, String body) throws Exception; }
  public static final class Config {
    public String apiKey=env("SIXTY_API_KEY",""); public String endpoint=env("SIXTY_ENDPOINT","https://ingest.sixty.sh");
    public String service=env("SIXTY_SERVICE","java-service"), environment=env("SIXTY_ENV","production"), release=env("SIXTY_RELEASE","");
    public Duration flushInterval=Duration.ofSeconds(15); public Transport transport; public Consumer<String> onWarn=System.err::println;
    private static String env(String key,String fallback){String v=System.getenv(key);return v==null||v.isBlank()?fallback:v;}
  }
  public static final class Scope implements AutoCloseable {
    private final Span span; private final Span prior; private boolean closed;
    private Scope(Span span,Span prior){this.span=span;this.prior=prior;}
    public Scope rows(long value){span.attrs.put("rows",Math.max(0,value));return this;}
    public Scope attribute(String key,Object value){if(safeKey(key)&&safeValue(value))span.attrs.put(key,value);return this;}
    public Scope error(Throwable error){span.error=redact(error);return this;}
    @Override public void close(){if(closed)return;closed=true;CURRENT.set(prior);finish(span);}
  }
  /** Captures the active span for work submitted to an Executor. */
  public static final class Context {
    private final Span span; private Context(Span span){this.span=span;}
    public Runnable wrap(Runnable work){return ()->{Span prior=CURRENT.get();CURRENT.set(span);try{work.run();}finally{CURRENT.set(prior);}};}
    public <T> Callable<T> wrap(Callable<T> work){return ()->{Span prior=CURRENT.get();CURRENT.set(span);try{return work.call();}finally{CURRENT.set(prior);}};}
  }
  static final class Span {
    final Kind kind;String name,identity;final Span parent;final long start=System.nanoTime();long duration,children,dbCalls,dbRows;Throwable error;final Map<String,Object> attrs=new ConcurrentHashMap<>();
    Span(Kind kind,String name,String identity,Span parent){this.kind=kind;this.name=name;this.identity=identity;this.parent=parent;}
  }
  static final class Stats {
    final String key,kind,name,sql;long count,errors,rowsSum,dbCallsSum,dbCallsMax;final Sketch duration=new Sketch(),self=new Sketch(),rows=new Sketch();
    Stats(Span s){kind=s.kind.wire;name=s.name;sql=s.kind==Kind.DB?s.identity:null;key=kind+'\u0001'+s.identity;}
    synchronized void add(Span s){count++;if(s.error!=null)errors++;double ms=s.duration/1e6;duration.add(ms);self.add(Math.max(0,(s.duration-s.children)/1e6));long rowsValue=s.kind==Kind.DB?number(s.attrs.get("rows")):s.dbRows;if(rowsValue>0){rows.add(rowsValue);rowsSum+=rowsValue;}dbCallsSum+=s.dbCalls;dbCallsMax=Math.max(dbCallsMax,s.dbCalls);}
  }
  static final class EdgeStats {long count,rowsSum;final Sketch duration=new Sketch();synchronized void add(Span child){count++;rowsSum+=child.kind==Kind.DB?number(child.attrs.get("rows")):child.dbRows;duration.add(child.duration/1e6);}}
  private static final int MAX_OPERATIONS=2000;
  private static final ThreadLocal<Span> CURRENT=new ThreadLocal<>(); private static volatile Agent agent;
  private Sixty(){}
  public static synchronized Agent init(Config config){if(agent!=null)return agent;if(config==null)config=new Config();if(config.apiKey==null||config.apiKey.isBlank()){config.onWarn.accept("sixty: no API key found; agent is inactive");return new Agent(config,false);}agent=new Agent(config,true);return agent;}
  public static boolean active(){return agent!=null&&agent.running;}
  public static Context captureContext(){return new Context(CURRENT.get());}
  public static Scope start(String name){return start(Kind.FUNCTION,name,name);}
  static Scope start(Kind kind,String name,String identity){Span prior=CURRENT.get();Span span=new Span(kind,name,identity==null?name:identity,prior);CURRENT.set(span);return new Scope(span,prior);}
  public static void trace(String name,Runnable work){if(!active()){work.run();return;}Scope scope=start(name);try{work.run();}catch(RuntimeException|Error e){scope.error(e);throw e;}finally{scope.close();}}
  static void finish(Span span){span.duration=System.nanoTime()-span.start;if(span.parent!=null){synchronized(span.parent){span.parent.children+=span.duration;}if(span.kind==Kind.DB){for(Span p=span.parent;p!=null;p=p.parent)synchronized(p){p.dbCalls++;p.dbRows+=number(span.attrs.get("rows"));}}}Agent a=agent;if(a!=null)a.record(span);}
  static long number(Object value){return value instanceof Number?Math.max(0,((Number)value).longValue()):0;}
  private static boolean safeKey(String key){return Set.of("method","route","status","rows","bytes","outbound").contains(key);}
  private static boolean safeValue(Object value){return value instanceof Number||value instanceof Boolean||(value instanceof String&&((String)value).length()<=200);}
  private static RuntimeException redact(Throwable error){String message=error==null?"":String.valueOf(error.getMessage());message=message.replaceAll("[\\w.+-]+@[\\w.-]+","<email>").replaceAll("https?://\\S+","<url>").replaceAll("(?i)(token|password|secret|authorization)\\s*[=:]\\s*\\S+","$1=<redacted>").replaceAll("\\b\\d{4,}\\b","<number>");return new RuntimeException(message);}

  public static final class Agent implements AutoCloseable {
    private final Config config;private final ConcurrentMap<String,Stats> operations=new ConcurrentHashMap<>();private final ConcurrentMap<String,EdgeStats> edges=new ConcurrentHashMap<>();private final ScheduledExecutorService scheduler;private final AtomicBoolean warnedCap=new AtomicBoolean();private final AtomicLong lastWarning=new AtomicLong();volatile boolean running;
    Agent(Config config,boolean running){this.config=config;this.running=running;if(running){scheduler=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"sixty-flush");t.setDaemon(true);return t;});scheduler.scheduleWithFixedDelay(this::flushSafe,config.flushInterval.toMillis(),config.flushInterval.toMillis(),TimeUnit.MILLISECONDS);}else scheduler=null;}
    void record(Span span){if(!running)return;String key=span.kind.wire+'\u0001'+span.identity;if(!operations.containsKey(key)&&operations.size()>=MAX_OPERATIONS){key=span.kind.wire+'\u0001'+"__overflow__";span.name="__overflow__";span.identity="__overflow__";if(warnedCap.compareAndSet(false,true))warn("operation cardinality cap reached; grouping as __overflow__");}operations.computeIfAbsent(key,k->new Stats(span)).add(span);if(span.parent!=null){String parent=span.parent.kind.wire+'\u0001'+span.parent.identity;edges.computeIfAbsent(parent+'\u0000'+key,k->new EdgeStats()).add(span);}}
    public void flush(){Map<String,Stats> window=new HashMap<>();operations.forEach((k,v)->{if(operations.remove(k,v))window.put(k,v);});Map<String,EdgeStats> edgeWindow=new HashMap<>();edges.forEach((k,v)->{if(edges.remove(k,v))edgeWindow.put(k,v);});if(window.isEmpty()&&edgeWindow.isEmpty())return;String body=payload(window,edgeWindow);try{transport().send(URI.create(trim(config.endpoint)+"/v1/ingest"),Map.of("content-type","application/json","authorization","Bearer "+config.apiKey),body);}catch(Exception e){warn("ingest unreachable: "+e.getClass().getSimpleName());}}
    private void flushSafe(){try{flush();}catch(Throwable e){warn("internal flush error: "+e.getClass().getSimpleName());}}
    private void warn(String message){long now=System.currentTimeMillis(),prior=lastWarning.get();if(prior!=0&&now-prior<60_000)return;if(lastWarning.compareAndSet(prior,now))config.onWarn.accept("sixty: "+message);}
    private Transport transport(){if(config.transport!=null)return config.transport;HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();return (uri,headers,body)->{HttpRequest.Builder b=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).POST(HttpRequest.BodyPublishers.ofString(body));headers.forEach(b::header);return client.send(b.build(),HttpResponse.BodyHandlers.discarding()).statusCode();};}
    private String payload(Map<String,Stats> window,Map<String,EdgeStats> edgeWindow){StringBuilder b=new StringBuilder("{\"resource\":{");field(b,"service",config.service);b.append(',');field(b,"environment",config.environment);b.append(',');field(b,"release",config.release);b.append("},\"metrics\":{\"windowStart\":").append(System.currentTimeMillis()).append(",\"windowEnd\":").append(System.currentTimeMillis()).append(",\"operations\":[");boolean first=true;for(Stats s:window.values()){if(!first)b.append(',');first=false;operationJson(b,s);}b.append("],\"edges\":[");first=true;for(Map.Entry<String,EdgeStats> entry:edgeWindow.entrySet()){if(!first)b.append(',');first=false;int split=entry.getKey().indexOf('\u0000');EdgeStats e=entry.getValue();b.append('{');field(b,"parentKey",entry.getKey().substring(0,split));b.append(',');field(b,"childKey",entry.getKey().substring(split+1));b.append(",\"count\":").append(e.count).append(",\"durationSketch\":");quote(b,e.duration.base64());b.append(",\"rowsSum\":").append(e.rowsSum).append('}');}return b.append("]},\"exemplars\":[],\"sentAt\":").append(System.currentTimeMillis()).append('}').toString();}
    @Override public synchronized void close(){if(!running)return;running=false;scheduler.shutdownNow();flush();if(agent==this)agent=null;CURRENT.remove();}
  }
  private static void operationJson(StringBuilder b,Stats s){b.append('{');field(b,"key",s.key);b.append(',');field(b,"kind",s.kind);b.append(',');field(b,"name",s.name);b.append(",\"normalizedSql\":");stringOrNull(b,s.sql);b.append(",\"sourceFile\":null,\"sourceLine\":null,\"frames\":[],\"plan\":null,\"count\":").append(s.count).append(",\"errors\":").append(s.errors);b.append(",\"durationSketch\":");quote(b,s.duration.base64());b.append(",\"selfSketch\":");quote(b,s.self.base64());b.append(",\"rowsSketch\":");if(s.rows.count()>0)quote(b,s.rows.base64());else b.append("null");b.append(",\"rowsSum\":").append(s.rowsSum).append(",\"dbCallsSum\":").append(s.dbCallsSum).append(",\"dbCallsMax\":").append(s.dbCallsMax).append(",\"bytesSketch\":null,\"bytesSum\":0,\"errorSamples\":[]}");}
  private static void field(StringBuilder b,String key,String value){quote(b,key);b.append(':');quote(b,value==null?"":value);}private static void stringOrNull(StringBuilder b,String s){if(s==null)b.append("null");else quote(b,s);}private static void quote(StringBuilder b,String s){b.append('"');for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c=='"'||c=='\\')b.append('\\').append(c);else if(c<32)b.append(String.format("\\u%04x",(int)c));else b.append(c);}b.append('"');}private static String trim(String s){return s.endsWith("/")?s.substring(0,s.length()-1):s;}
}
