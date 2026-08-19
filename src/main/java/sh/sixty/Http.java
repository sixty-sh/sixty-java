package sh.sixty;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;

/** Instrumentation for the JDK HTTP server. Framework adapters can use request() directly. */
public final class Http {
  private Http(){}
  public static HttpHandler wrap(HttpHandler next){return exchange->{String path=templatePath(exchange.getRequestURI().getPath());Sixty.Scope scope=request(exchange.getRequestMethod(),path);try{next.handle(exchange);}catch(IOException|RuntimeException|Error e){scope.error(e);throw e;}finally{scope.close();}};}
  public static Sixty.Scope request(String method,String route){return Sixty.start(Sixty.Kind.HTTP,method+" "+route,method+" "+route).attribute("method",method).attribute("route",route);}
  public static String templatePath(String path){if(path==null||path.isEmpty())return "/";String[] parts=path.split("/",-1);for(int i=0;i<parts.length;i++){String p=parts[i];if(p.matches("\\d+")||p.matches("(?i)[0-9a-f]{8}-[0-9a-f-]{27,}")||p.contains("@")||p.length()>40)parts[i]=":id";}return String.join("/",parts);}
}
