package sh.sixty;

import java.util.Locale;
import java.util.regex.*;

public final class Sql {
  private static final Pattern COMMENTS=Pattern.compile("(?s)/\\*.*?\\*/|--[^\\r\\n]*");
  private static final Pattern STRINGS=Pattern.compile("'(?:''|[^'])*'");
  private static final Pattern NUMBERS=Pattern.compile("(?<![\\w.$\"])[+-]?(?:0x[0-9a-fA-F]+|\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)");
  private static final Pattern PARAMS=Pattern.compile("\\$\\d+");
  private static final Pattern SPACE=Pattern.compile("\\s+");
  private static final Pattern LIST=Pattern.compile("(?i)\\bin\\s*\\(\\s*\\?(?:\\s*,\\s*\\?)+\\s*\\)");
  private static final Pattern RELATION=Pattern.compile("(?i)\\b(?:from|into|update|join)\\s+(?:[A-Za-z_][\\w$]*\\.)?\"?([A-Za-z_][\\w$]*)");
  private Sql(){}
  public static String normalize(String sql){if(sql==null)return "";String s=COMMENTS.matcher(sql).replaceAll(" ");s=STRINGS.matcher(s).replaceAll("?");s=PARAMS.matcher(s).replaceAll("?");s=NUMBERS.matcher(s).replaceAll("?");s=LIST.matcher(s).replaceAll("in (?)");s=SPACE.matcher(s).replaceAll(" ").trim();return s.replaceAll("\\s*([(),;])\\s*","$1");}
  public static String operation(String normalized){String text=normalized==null?"":normalized.trim();String verb=text.isEmpty()?"query":text.split("\\s+",2)[0].toLowerCase(Locale.ROOT);Matcher m=RELATION.matcher(text);return m.find()?verb+":"+m.group(1):verb;}
}
