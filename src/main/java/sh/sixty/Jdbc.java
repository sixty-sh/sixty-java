package sh.sixty;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.lang.reflect.*;
import java.sql.*;
import java.util.logging.Logger;

/** Dependency-free JDBC instrumentation. Values bound to prepared statements are never inspected. */
public final class Jdbc {
  private Jdbc(){}
  public static DataSource wrap(DataSource source){return new WrappedDataSource(source);}
  private static final class WrappedDataSource implements DataSource {
    private final DataSource delegate; WrappedDataSource(DataSource delegate){this.delegate=delegate;}
    public Connection getConnection() throws SQLException{return connection(delegate.getConnection());}
    public Connection getConnection(String u,String p)throws SQLException{return connection(delegate.getConnection(u,p));}
    public PrintWriter getLogWriter()throws SQLException{return delegate.getLogWriter();}public void setLogWriter(PrintWriter w)throws SQLException{delegate.setLogWriter(w);}public void setLoginTimeout(int s)throws SQLException{delegate.setLoginTimeout(s);}public int getLoginTimeout()throws SQLException{return delegate.getLoginTimeout();}public Logger getParentLogger()throws SQLFeatureNotSupportedException{return delegate.getParentLogger();}public <T>T unwrap(Class<T> t)throws SQLException{return delegate.unwrap(t);}public boolean isWrapperFor(Class<?> t)throws SQLException{return delegate.isWrapperFor(t);}
  }
  private static Connection connection(Connection c){return proxy(Connection.class,c,(method,args)->{
    Object result=invoke(c,method,args);
    if(result instanceof PreparedStatement && args!=null && args.length>0 && args[0] instanceof String)return statement((Statement)result,(String)args[0]);
    if(result instanceof Statement)return statement((Statement)result,null);
    return result;
  });}
  private static Statement statement(Statement statement,String prepared){Class<?> api=statement instanceof CallableStatement?CallableStatement.class:statement instanceof PreparedStatement?PreparedStatement.class:Statement.class;return proxy(api,statement,(method,args)->{
    String name=method.getName();String sql=prepared;
    if(sql==null&&args!=null&&args.length>0&&args[0] instanceof String&&(name.startsWith("execute")||name.equals("addBatch")))sql=(String)args[0];
    if(sql==null||!name.startsWith("execute"))return invoke(statement,method,args);
    String normalized=Sql.normalize(sql);Sixty.Scope scope=Sixty.start(Sixty.Kind.DB,Sql.operation(normalized),normalized).attribute("normalizedSql",normalized);
    try{Object result=invoke(statement,method,args);if(result instanceof ResultSet)return rows((ResultSet)result,scope);long count=statement.getUpdateCount();if(count>=0)scope.rows(count);scope.close();return result;}catch(Throwable e){scope.error(e);scope.close();throw e;}
  });}
  private static ResultSet rows(ResultSet rs,Sixty.Scope scope){final long[] count={0};final boolean[] closed={false};return proxy(ResultSet.class,rs,(method,args)->{try{Object result=invoke(rs,method,args);if(method.getName().equals("next")&&Boolean.TRUE.equals(result))count[0]++;if(method.getName().equals("close")){scope.rows(count[0]);scope.close();closed[0]=true;}return result;}catch(Throwable e){scope.error(e);scope.close();closed[0]=true;throw e;}});}
  private interface Call{Object call(Method method,Object[] args)throws Throwable;}
  @SuppressWarnings("unchecked") private static <T>T proxy(Class<?> api,Object target,Call call){return (T)Proxy.newProxyInstance(Jdbc.class.getClassLoader(),new Class<?>[]{api},(p,m,a)->{if(m.getDeclaringClass()==Object.class)return invoke(target,m,a);return call.call(m,a);});}
  private static Object invoke(Object target,Method method,Object[] args)throws Throwable{try{return method.invoke(target,args);}catch(InvocationTargetException e){throw e.getCause();}}
}
