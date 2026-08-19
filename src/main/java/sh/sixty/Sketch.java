package sh.sixty;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

final class Sketch {
  private static final double ALPHA=.01, GAMMA=(1+ALPHA)/(1-ALPHA), INV=1/Math.log(GAMMA), MIN=1e-9;
  private final Map<Integer,Long> buckets=new HashMap<>();
  private long zeros,count; private double sum,min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
  void add(double value){ if(!Double.isFinite(value))return; value=Math.max(0,value); count++;sum+=value;min=Math.min(min,value);max=Math.max(max,value);if(value<MIN)zeros++;else buckets.merge((int)Math.ceil(Math.log(value)*INV),1L,Long::sum); }
  long count(){return count;}
  String base64(){
    List<Integer> keys=new ArrayList<>(buckets.keySet());Collections.sort(keys);
    byte[] body=new byte[keys.size()*20];int p=0,prev=0;
    for(int key:keys){p=varint(body,p,zigzag(key-prev));p=varint(body,p,buckets.get(key));prev=key;}
    ByteBuffer out=ByteBuffer.allocate(43+p).order(ByteOrder.LITTLE_ENDIAN);
    out.put((byte)0xd5).put((byte)1).putDouble(ALPHA).putDouble(zeros).putDouble(sum)
      .putDouble(count==0?0:min).putDouble(count==0?0:max).put((byte)(keys.isEmpty()?0:1)).put(body,0,p);
    return Base64.getEncoder().encodeToString(out.array());
  }
  private static long zigzag(int n){return ((long)n<<1)^(n>>31);}
  private static int varint(byte[] out,int p,long n){while(n>=128){out[p++]=(byte)(n|128);n>>>=7;}out[p++]=(byte)n;return p;}
}
