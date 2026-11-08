package com.ems.teachmate.questionbank.infrastructure.extraction.docx;

import java.util.*;
import org.w3c.dom.Node;

/** Converts only known OOXML math nodes; unknown constructs remain visible evidence. */
public final class OmmlToLatex {
  public record Result(String latex, boolean supported) {}

  public Result convert(Node node) {
    String n = node.getLocalName();
    if (n == null) return new Result("", true);
    List<Node> children = children(node);
    boolean supported = children.stream().map(this::convert).allMatch(Result::supported);
    String value =
        switch (n) {
          case "t" -> escape(text(node));
          case "f" -> "\\frac{" + part(node, "num") + "}{" + part(node, "den") + "}";
          case "sSup" -> scriptBase(part(node, "e")) + "^{" + part(node, "sup") + "}";
          case "sSub" -> scriptBase(part(node, "e")) + "_{" + part(node, "sub") + "}";
          case "sSubSup" ->
              scriptBase(part(node, "e"))
                  + "_{"
                  + part(node, "sub")
                  + "}^{"
                  + part(node, "sup")
                  + "}";
          case "rad" ->
              "\\sqrt"
                  + (part(node, "deg").isBlank() ? "" : "[" + part(node, "deg") + "]")
                  + "{"
                  + part(node, "e")
                  + "}";
          case "nary" -> {
            String c = property(node, "naryPr", "chr", "∫");
            String op =
                switch (c) {
                  case "∫" -> "\\int";
                  case "∑" -> "\\sum";
                  case "∏" -> "\\prod";
                  default -> escape(c);
                };
            yield op + limit(node, "sub", "_") + limit(node, "sup", "^") + " " + part(node, "e");
          }
          case "d" -> {
            String begin = property(node, "dPr", "begChr", "("),
                end = property(node, "dPr", "endChr", ")");
            if (begin.equals("{") && descendant(node, "eqArr")) yield joinedElements(node, "e", "");
            String sep = property(node, "dPr", "sepChr", "|");
            yield "\\left"
                + delimiter(begin)
                + joinedElements(node, "e", escape(sep))
                + "\\right"
                + delimiter(end);
          }
          case "func" -> {
            String arg = part(node, "e");
            yield function(part(node, "fName")) + (arg.startsWith("\\left") ? "" : " ") + arg;
          }
          case "acc" ->
              (property(node, "accPr", "chr", "̂").equals("⃗") ? "\\overrightarrow" : "\\hat")
                  + "{"
                  + part(node, "e")
                  + "}";
          case "bar" -> "\\overline{" + part(node, "e") + "}";
          case "eqArr" -> "\\begin{cases}" + joinedElements(node, "e", " \\\\ ") + "\\end{cases}";
          case "m" -> "\\begin{matrix}" + joinedElements(node, "mr", " \\\\ ") + "\\end{matrix}";
          case "mr" -> joinedElements(node, "e", " & ");
          case "limLow" -> part(node, "e") + "_{" + part(node, "lim") + "}";
          case "limUpp" -> part(node, "e") + "^{" + part(node, "lim") + "}";
          case "box", "borderBox" -> part(node, "e");
          case "groupChr" -> part(node, "e");
          default -> join(children);
        };
    Set<String> known =
        Set.of(
            "oMath",
            "oMathPara",
            "r",
            "t",
            "e",
            "num",
            "den",
            "sub",
            "sup",
            "deg",
            "lim",
            "fName",
            "f",
            "sSup",
            "sSub",
            "sSubSup",
            "rad",
            "nary",
            "d",
            "func",
            "acc",
            "bar",
            "eqArr",
            "m",
            "mr",
            "limLow",
            "limUpp",
            "box",
            "borderBox");
    if (n.endsWith("Pr") || isProperty(n)) return new Result("", true);
    if (n.equals("acc") && !Set.of("⃗", "̂").contains(property(node, "accPr", "chr", "̂")))
      supported = false;
    if (n.equals("nary") && !Set.of("∫", "∑", "∏").contains(property(node, "naryPr", "chr", "∫")))
      supported = false;
    return new Result(value, supported && known.contains(n));
  }

  private boolean isProperty(String n) {
    return Set.of("ctrlPr", "sty", "scr", "nor", "brk", "aln").contains(n);
  }

  private String join(List<Node> nodes) {
    StringBuilder s = new StringBuilder();
    for (Node n : nodes) s.append(convert(n).latex());
    return s.toString();
  }

  private String part(Node n, String name) {
    return children(n).stream()
        .filter(x -> name.equals(x.getLocalName()))
        .map(x -> convert(x).latex())
        .findFirst()
        .orElse("");
  }

  private String joinedElements(Node n, String name, String sep) {
    return String.join(
        sep,
        children(n).stream()
            .filter(x -> name.equals(x.getLocalName()))
            .map(x -> convert(x).latex())
            .toList());
  }

  private String limit(Node n, String name, String op) {
    String s = part(n, name);
    return s.isBlank() ? "" : op + "{" + s + "}";
  }

  private String scriptBase(String s) {
    return s.matches("log|ln|sin|cos|tan|lim|exp") ? "\\" + s : "{" + s + "}";
  }

  private String function(String s) {
    return s.replaceAll("(?<![A-Za-z\\\\])(log|ln|sin|cos|tan|lim|exp)", "\\\\$1")
        .replaceAll("\\{(\\\\(?:log|ln|sin|cos|tan|lim|exp))\\}", "$1");
  }

  private String property(Node n, String pr, String prop, String fallback) {
    for (Node p : children(n))
      if (pr.equals(p.getLocalName()))
        for (Node c : children(p))
          if (prop.equals(c.getLocalName())) {
            Node a =
                c.getAttributes()
                    .getNamedItemNS(
                        "http://schemas.openxmlformats.org/officeDocument/2006/math", "val");
            return a == null ? fallback : a.getNodeValue();
          }
    return fallback;
  }

  private String delimiter(String s) {
    return s.isEmpty() ? "." : s.equals("{") ? "\\{" : s.equals("}") ? "\\}" : s;
  }

  private boolean descendant(Node n, String name) {
    for (Node c : children(n))
      if (name.equals(c.getLocalName()) || descendant(c, name)) return true;
    return false;
  }

  public static String text(Node n) {
    StringBuilder out = new StringBuilder();
    for (Node c = n.getFirstChild(); c != null; c = c.getNextSibling()) {
      if (c.getNodeType() == Node.TEXT_NODE || c.getNodeType() == Node.CDATA_SECTION_NODE)
        out.append(c.getNodeValue());
      else out.append(text(c));
    }
    return out.toString();
  }

  public static List<Node> children(Node n) {
    ArrayList<Node> out = new ArrayList<Node>();
    for (Node c = n.getFirstChild(); c != null; c = c.getNextSibling())
      if (c.getNodeType() == Node.ELEMENT_NODE) out.add(c);
    return out;
  }

  static String escape(String s) {
    StringBuilder b = new StringBuilder();
    for (char c : s.toCharArray())
      b.append(
          switch (c) {
            case '{', '}', '%', '#', '&', '_', '^' -> "\\" + c;
            case '\\' -> "\\backslash ";
            case '≠' -> "\\neq ";
            case '≤' -> "\\leq ";
            case '≥' -> "\\geq ";
            case '∈' -> "\\in ";
            case '′', '’' -> "'";
            case '∞' -> "\\infty ";
            case '∫' -> "\\int ";
            case '∑' -> "\\sum ";
            case 'π' -> "\\pi ";
            case 'α' -> "\\alpha ";
            case 'β' -> "\\beta ";
            default -> String.valueOf(c);
          });
    return b.toString();
  }
}
