# sixty for Java

Dependency-free performance drift detection for Java 11+ services.

```xml
<dependency>
  <groupId>sh.sixty</groupId>
  <artifactId>sixty-java</artifactId>
  <version>0.1.0</version>
</dependency>
```

```java
Sixty.Agent agent = Sixty.init(new Sixty.Config());
DataSource dataSource = Jdbc.wrap(realDataSource);

try (Sixty.Scope ignored = Sixty.start("orders.list")) {
  // work is attributed here; wrapped JDBC records statement shape and rows
}

Runtime.getRuntime().addShutdownHook(new Thread(agent::close));
```

The runtime has no dependencies. JDBC statement values are never inspected or transmitted: only a literal-free normalized SQL shape leaves the process. Aggregation is capped at 2,000 operation identities, export runs on a daemon thread, requests have a ten-second deadline, and agent failures do not fail application work.

`Jdbc.wrap` works with any `javax.sql.DataSource`. `Http.wrap` covers the JDK HTTP server; Spring, Jakarta Servlet and executor context adapters are planned before claiming full Node parity.
