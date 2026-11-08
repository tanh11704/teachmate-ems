package com.ems.teachmate.questionbank.infrastructure.extraction.docx;

import com.ems.teachmate.questionbank.infrastructure.extraction.docx.OmmlToLatex.Result;
import java.util.*;
import java.util.function.IntConsumer;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.openxmlformats.schemas.officeDocument.x2006.extendedProperties.CTProperties;
import org.w3c.dom.Node;

public final class DocxBlockReader {
  public record Style(boolean bold, boolean underline, String color, boolean highlight) {
    public boolean marked() {
      return bold
          || underline
          || highlight
          || (color != null
              && !Set.of("000000", "auto", "000").contains(color.toLowerCase(Locale.ROOT)));
    }
  }

  public record Inline(String text, Style style, boolean supported) {}

  public sealed interface Block permits Paragraph, Table {
    Integer pageIndex();

    Integer pageEnd();

    String text();
  }

  public record Paragraph(List<Inline> inlines, Integer pageIndex, Integer pageEnd)
      implements Block {
    public String text() {
      return String.join("", inlines.stream().map(Inline::text).toList());
    }
  }

  public record Table(List<List<Paragraph>> rows, Integer pageIndex) implements Block {
    public Integer pageEnd() {
      return rows.stream()
          .flatMap(Collection::stream)
          .map(Paragraph::pageEnd)
          .filter(Objects::nonNull)
          .max(Integer::compareTo)
          .orElse(null);
    }

    public String text() {
      ArrayList<String> lines =
          new ArrayList<>(
              rows.stream()
                  .map(
                      row ->
                          "| "
                              + String.join(
                                  " | ",
                                  row.stream()
                                      .map(Paragraph::text)
                                      .map(s -> s.replace("|", "\\|").replace("\n", "<br>"))
                                      .toList())
                              + " |")
                  .toList());
      if (!rows.isEmpty())
        lines.add(
            1,
            "| " + String.join(" | ", Collections.nCopies(rows.getFirst().size(), "---")) + " |");
      return String.join("\n", lines);
    }
  }

  private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
  private final DocxMediaExtractor media;
  private final OmmlToLatex math = new OmmlToLatex();
  private int page = 1;
  private boolean hasPageBreak;
  private Integer declaredPages;
  private final Style normal = new Style(false, false, null, false);

  public DocxBlockReader(DocxMediaExtractor media) {
    this.media = media;
  }

  public List<Block> read(XWPFDocument document) {
    return read(document, index -> {});
  }

  public List<Block> read(XWPFDocument document, IntConsumer progress) {
    page = 1;
    hasPageBreak = false;
    CTProperties properties =
        document.getProperties().getExtendedProperties().getUnderlyingProperties();
    declaredPages =
        properties.isSetPages() && properties.getPages() > 0 ? properties.getPages() : null;
    ArrayList<Block> out = new ArrayList<Block>();
    for (Node n : OmmlToLatex.children(document.getDocument().getBody().getDomNode())) {
      if ("p".equals(n.getLocalName())) out.add(paragraph(n, false));
      if ("tbl".equals(n.getLocalName())) out.add(table(n));
      progress.accept(out.size());
    }
    if (!hasPageBreak) return out.stream().map(this::withoutPageLocations).toList();
    return out;
  }

  private Block withoutPageLocations(Block block) {
    if (block instanceof Paragraph p) return new Paragraph(p.inlines(), null, null);
    Table table = (Table) block;
    return new Table(
        table.rows().stream()
            .map(row -> row.stream().map(p -> new Paragraph(p.inlines(), null, null)).toList())
            .toList(),
        null);
  }

  public Integer pageCount() {
    if (declaredPages == null) {
      if (hasPageBreak) return page;
      return null;
    }
    if (hasPageBreak) return Math.max(page, declaredPages);
    return declaredPages;
  }

  private Paragraph paragraph(Node node, boolean inTable) {
    int start = page;
    ArrayList<Inline> out = new ArrayList<Inline>();
    walk(node, normal, out);
    boolean standalone = out.stream().allMatch(i -> i.text().isBlank() || i.text().startsWith("$"));
    if (standalone && !inTable)
      out.replaceAll(
          i ->
              i.text().startsWith("$")
                  ? new Inline("$" + i.text() + "$", i.style(), i.supported())
                  : i);
    return new Paragraph(List.copyOf(out), start, page);
  }

  private void walk(Node node, Style style, List<Inline> out) {
    String n = node.getLocalName();
    String ns = node.getNamespaceURI();
    if ("http://schemas.openxmlformats.org/officeDocument/2006/math".equals(ns)
        && ("oMath".equals(n) || "oMathPara".equals(n))) {
      Result result = math.convert(node);
      out.add(new Inline("$" + result.latex() + "$", style, result.supported()));
      return;
    }
    if (W.equals(ns) && "r".equals(n)) style = style(node);
    if (W.equals(ns) && "t".equals(n)) {
      out.add(new Inline(OmmlToLatex.text(node), style, true));
      return;
    }
    if ("blip".equals(n) || "imagedata".equals(n)) {
      String ref =
          attribute(
              node, "http://schemas.openxmlformats.org/officeDocument/2006/relationships", "embed");
      if (ref.isBlank())
        ref =
            attribute(
                node, "http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id");
      String text = media.image(ref);
      out.add(new Inline(text, style, !text.contains("không hỗ trợ")));
      return;
    }
    if (W.equals(ns) && "tab".equals(n)) out.add(new Inline("\t", style, true));
    if (W.equals(ns) && "br".equals(n)) {
      out.add(new Inline("\n", style, true));
      if ("page".equals(attribute(node, W, "type"))) {
        page++;
        hasPageBreak = true;
      }
    }
    if ("lastRenderedPageBreak".equals(n)) {
      page++;
      hasPageBreak = true;
    }
    if (n != null && (n.endsWith("Pr") || "fallback".equalsIgnoreCase(n))) return;
    for (Node c : OmmlToLatex.children(node)) walk(c, style, out);
  }

  private Style style(Node run) {
    boolean bold = false, underline = false, highlight = false;
    String color = null;
    for (Node n : OmmlToLatex.children(run))
      if ("rPr".equals(n.getLocalName()))
        for (Node p : OmmlToLatex.children(n)) {
          String v = attribute(p, W, "val");
          boolean enabled = !Set.of("0", "false", "off", "none").contains(v);
          switch (p.getLocalName()) {
            case "b" -> bold = enabled;
            case "u" -> underline = enabled;
            case "color" -> color = v;
            case "highlight" -> highlight = enabled;
            default -> {}
          }
        }
    return new Style(bold, underline, color, highlight);
  }

  private Table table(Node node) {
    int start = page;
    ArrayList<List<Paragraph>> rows = new ArrayList<List<Paragraph>>();
    HashMap<Integer, Paragraph> prior = new HashMap<Integer, Paragraph>();
    for (Node r : OmmlToLatex.children(node))
      if ("tr".equals(r.getLocalName())) {
        ArrayList<Paragraph> row = new ArrayList<Paragraph>();
        int column = 0;
        for (Node c : OmmlToLatex.children(r))
          if ("tc".equals(c.getLocalName())) {
            ArrayList<Inline> inlines = new ArrayList<Inline>();
            int cellPage = page, span = 1;
            boolean continuation = false;
            for (Node x : OmmlToLatex.children(c)) {
              if ("p".equals(x.getLocalName())) {
                if (!inlines.isEmpty()) inlines.add(new Inline("\n", normal, true));
                inlines.addAll(paragraph(x, true).inlines());
              }
              if ("tcPr".equals(x.getLocalName()))
                for (Node prop : OmmlToLatex.children(x)) {
                  if ("gridSpan".equals(prop.getLocalName()))
                    try {
                      span = Integer.parseInt(attribute(prop, W, "val"));
                    } catch (NumberFormatException ignored) {
                    }
                  if ("vMerge".equals(prop.getLocalName()))
                    continuation = !"restart".equals(attribute(prop, W, "val"));
                }
            }
            Paragraph cell = new Paragraph(inlines, cellPage, page);
            if (continuation) cell = prior.getOrDefault(column, cell);
            for (int i = 0; i < Math.min(span, 100); i++) {
              row.add(cell);
              prior.put(column++, cell);
            }
          }
        rows.add(row);
      }
    return new Table(rows, start);
  }

  private static String attribute(Node n, String ns, String key) {
    Node a = n.getAttributes().getNamedItemNS(ns, key);
    return a == null ? "" : a.getNodeValue();
  }
}
