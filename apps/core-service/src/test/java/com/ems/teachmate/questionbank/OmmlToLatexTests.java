package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.questionbank.infrastructure.extraction.docx.OmmlToLatex;
import com.ems.teachmate.questionbank.infrastructure.extraction.docx.OmmlToLatex.Result;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.w3c.dom.Document;

class OmmlToLatexTests {
  static String t(String text) {
    return "<m:r><m:t>" + text + "</m:t></m:r>";
  }

  static String e(String name, String text) {
    return "<m:" + name + ">" + t(text) + "</m:" + name + ">";
  }

  static Stream<Arguments> cases() {
    return Stream.of(
        Arguments.of(
            "<m:sSub>"
                + e("e", "log")
                + e("sub", "3")
                + "</m:sSub><m:d>"
                + e("e", "3x")
                + "</m:d>"
                + t("=2"),
            "\\log_{3}\\left(3x\\right)=2"),
        Arguments.of(
            "<m:f>" + e("num", "ax+b") + e("den", "cx+d") + "</m:f>", "\\frac{ax+b}{cx+d}"),
        Arguments.of("<m:sSup>" + e("e", "x") + e("sup", "2") + "</m:sSup>", "{x}^{2}"),
        Arguments.of("<m:sSub>" + e("e", "x") + e("sub", "1") + "</m:sSub>", "{x}_{1}"),
        Arguments.of(
            "<m:sSubSup>" + e("e", "x") + e("sub", "1") + e("sup", "2") + "</m:sSubSup>",
            "{x}_{1}^{2}"),
        Arguments.of("<m:rad>" + e("e", "x") + "</m:rad>", "\\sqrt{x}"),
        Arguments.of("<m:rad>" + e("deg", "3") + e("e", "x") + "</m:rad>", "\\sqrt[3]{x}"),
        Arguments.of(
            "<m:nary><m:naryPr><m:chr m:val=\"∫\"/></m:naryPr>"
                + e("sub", "a")
                + e("sup", "b")
                + e("e", "x")
                + "</m:nary>",
            "\\int_{a}^{b} x"),
        Arguments.of(
            "<m:nary><m:naryPr><m:chr m:val=\"∑\"/></m:naryPr>"
                + e("sub", "i")
                + e("sup", "n")
                + e("e", "x")
                + "</m:nary>",
            "\\sum_{i}^{n} x"),
        Arguments.of(
            "<m:nary><m:naryPr><m:chr m:val=\"∏\"/></m:naryPr>" + e("e", "x") + "</m:nary>",
            "\\prod x"),
        Arguments.of(
            "<m:d><m:dPr><m:begChr m:val=\"[\"/><m:endChr m:val=\")\"/></m:dPr>"
                + e("e", "10;20")
                + "</m:d>",
            "\\left[10;20\\right)"),
        Arguments.of(
            "<m:func><m:fName><m:sSub>"
                + e("e", "log")
                + e("sub", "3")
                + "</m:sSub></m:fName><m:e><m:d>"
                + e("e", "3x")
                + "</m:d></m:e></m:func>"
                + t("=2"),
            "\\log_{3}\\left(3x\\right)=2"),
        Arguments.of("<m:func>" + e("fName", "sin") + e("e", "x") + "</m:func>", "\\sin x"),
        Arguments.of(
            "<m:acc><m:accPr><m:chr m:val=\"⃗\"/></m:accPr>" + e("e", "AD") + "</m:acc>",
            "\\overrightarrow{AD}"),
        Arguments.of("<m:bar>" + e("e", "AB") + "</m:bar>", "\\overline{AB}"),
        Arguments.of(
            "<m:d><m:dPr><m:begChr m:val=\"{\"/><m:endChr m:val=\"\"/></m:dPr><m:e><m:eqArr>"
                + e("e", "x≥0")
                + e("e", "y≤1")
                + "</m:eqArr></m:e></m:d>",
            "\\begin{cases}x\\geq 0 \\\\ y\\leq 1\\end{cases}"),
        Arguments.of(
            "<m:m><m:mr>" + e("e", "1") + e("e", "2") + "</m:mr></m:m>",
            "\\begin{matrix}1 & 2\\end{matrix}"),
        Arguments.of(
            t("{}%#&amp;_^\\≠≤≥∈′"), "\\{\\}\\%\\#\\&\\_\\^\\backslash \\neq \\leq \\geq \\in '"),
        Arguments.of("<m:limLow>" + e("e", "lim") + e("lim", "x→0") + "</m:limLow>", "lim_{x→0}"),
        Arguments.of("<m:limUpp>" + e("e", "x") + e("lim", "n") + "</m:limUpp>", "x^{n}"),
        Arguments.of("<m:box>" + e("e", "x") + "</m:box>", "x"),
        Arguments.of("<m:borderBox>" + e("e", "x") + "</m:borderBox>", "x"));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void convertsSupportedConstructs(String xml, String expected) throws Exception {
    Result result = convert(xml);
    assertThat(result.latex()).isEqualTo(expected);
    assertThat(result.supported()).isTrue();
  }

  @Test
  void groupCharactersRequireReviewUntilTheirLayoutIsSupported() throws Exception {
    Result result = convert("<m:groupChr>" + e("e", "x") + "</m:groupChr>");
    assertThat(result.latex()).isEqualTo("x");
    assertThat(result.supported()).isFalse();
  }

  @Test
  void unknownNodesKeepLinearEvidence() {
    try {
      Result result = convert("<m:phant>" + e("e", "x") + "</m:phant>");
      assertThat(result.latex()).isEqualTo("x");
      assertThat(result.supported()).isFalse();
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  static Result convert(String xml) throws Exception {
    DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
    f.setNamespaceAware(true);
    Document doc =
        f.newDocumentBuilder()
            .parse(
                new ByteArrayInputStream(
                    ("<m:oMath xmlns:m=\"http://schemas.openxmlformats.org/officeDocument/2006/math\">"
                            + xml
                            + "</m:oMath>")
                        .getBytes(StandardCharsets.UTF_8)));
    return new OmmlToLatex().convert(doc.getDocumentElement());
  }
}
