package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.questionbank.application.port.out.QuestionDocumentExtractor.Extraction;
import com.ems.teachmate.questionbank.domain.exception.QuestionImportException;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.questionbank.infrastructure.extraction.DocxQuestionExtractor;
import com.ems.teachmate.questionbank.infrastructure.extraction.docx.*;
import com.ems.teachmate.questionbank.infrastructure.extraction.docx.DocxBlockReader.Block;
import com.ems.teachmate.questionbank.infrastructure.extraction.docx.DocxBlockReader.Inline;
import com.ems.teachmate.questionbank.infrastructure.extraction.docx.DocxBlockReader.Paragraph;
import com.ems.teachmate.questionbank.infrastructure.extraction.docx.DocxBlockReader.Table;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.poi.xwpf.usermodel.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

public class DocxQuestionExtractorTests {
  final DocxQuestionExtractor extractor = new DocxQuestionExtractor();

  @Test
  void sectionsOptionsSharedPassagesAnswersAndUnknownTypes() throws Exception {
    Extraction result =
        parse(
            "PHẦN I\nCâu 1. Test?\nA.\tA. One\tB. Two\tC. Three\tD. Four\nĐáp án: B\nLời giải: Because\nPHẦN II\nCâu 1. Statements\na) One\nb) Two\nc) Three\nd) Four\nĐáp án: ĐSĐS\nPHẦN III\nDựa vào thông tin sau trả lời câu 1–2\nCâu 1. Number?\nĐáp án: 2\nCâu 2. Number?\nĐáp án: 3");
    assertThat(result.candidates()).hasSize(4);
    ExtractedQuestion a = result.candidates().getFirst();
    assertThat(a.type()).isEqualTo(QuestionType.MULTIPLE_CHOICE);
    assertThat(a.answerItems()).hasSize(4);
    assertThat(a.answerItems().getFirst().content()).isEqualTo("One");
    assertThat(a.answerItems().get(1).correct()).isTrue();
    assertThat(a.gradingGuide()).isEqualTo("Because");
    assertThat(a.content()).doesNotContain("Lời giải", "PHẦN");
    assertThat(result.candidates().get(1).type()).isEqualTo(QuestionType.TRUE_FALSE);
    assertThat(result.candidates().get(1).answerItems())
        .extracting(AnswerItem::correct)
        .containsExactly(true, false, true, false);
    assertThat(result.candidates().get(2).type()).isEqualTo(QuestionType.SHORT_ANSWER);
    assertThat(result.candidates().get(2).unresolved()).contains("content", "taxonomy");
    assertThat(parse("Câu 1. Explain this").candidates().getFirst().type()).isNull();
  }

  @Test
  void readsAnswerTablesAndDoesNotGuessMissingAnswers() throws Exception {
    List<ExtractedQuestion> q =
        parse(
                "PHẦN I\nCâu 1. One\nA. a\tB. b\tC. c\tD. d\nCâu 2. Two\nA. a\tB. b\tC. c\tD. d\nBẢNG ĐÁP ÁN\n1-A")
            .candidates();
    assertThat(q.getFirst().confidence().get("answer")).isEqualTo(0.95);
    assertThat(q.get(1).unresolved()).contains("answer");
    try (XWPFDocument doc = new XWPFDocument()) {
      paragraph(doc, "PHẦN I");
      paragraph(doc, "Câu 1. Table");
      paragraph(doc, "A. a\tB. b\tC. c\tD. d");
      paragraph(doc, "ĐÁP ÁN");
      XWPFTable t = doc.createTable(2, 1);
      t.getRow(0).getCell(0).setText("1");
      t.getRow(1).getCell(0).setText("C");
      ExtractedQuestion a = extract(doc).candidates().getFirst();
      assertThat(a.answerItems().get(2).correct()).isTrue();
    }
  }

  @Test
  void labelledTrueFalseAnswersInTextAndTableHaveHighConfidence() throws Exception {
    String question = "PHẦN II\nCâu 1. Statements\na) One\nb) Two\nc) Three\nd) Four\n";
    for (String key :
        List.of("Đáp án: a) Đ b) S c) Đ d) S", "BẢNG ĐÁP ÁN\nPHẦN II\n1. a) Đ b) S c) Đ d) S")) {
      ExtractedQuestion q = parse(question + key).candidates().getFirst();
      assertThat(q.confidence().get("answer")).isEqualTo(0.95);
      assertThat(q.answerItems())
          .extracting(AnswerItem::correct)
          .containsExactly(true, false, true, false);
    }
  }

  @Test
  void formattingIsOnlyWeakEvidenceAndTextWinsConflicts() throws Exception {
    try (XWPFDocument doc = new XWPFDocument()) {
      paragraph(doc, "PHẦN I");
      paragraph(doc, "Câu 1. Question");
      for (char c = 'A'; c <= 'D'; c++) {
        XWPFRun r = doc.createParagraph().createRun();
        r.setBold(c == 'B');
        r.setText(c + ". Value");
      }
      ExtractedQuestion a = extract(doc).candidates().getFirst();
      assertThat(a.confidence().get("answer")).isEqualTo(0.6);
      assertThat(a.unresolved()).contains("answer");
      paragraph(doc, "Đáp án: C");
      a = extract(doc).candidates().getFirst();
      assertThat(a.confidence().get("answer")).isEqualTo(0.5);
      assertThat(a.answerItems().get(2).correct()).isTrue();
    }
    try (XWPFDocument doc = new XWPFDocument()) {
      paragraph(doc, "Câu 1. Question");
      for (char c = 'A'; c <= 'D'; c++) {
        XWPFRun r = doc.createParagraph().createRun();
        r.setBold(true);
        r.setText(c + ". Value");
      }
      assertThat(extract(doc).candidates().getFirst().answerItems()).noneMatch(AnswerItem::correct);
    }
  }

  @Test
  void narrativeChonIsNeverAnAnswerMarker() throws Exception {
    List<ExtractedQuestion> questions =
        parse(
                "PHẦN III\nCâu 1. Chọn lọc tự nhiên thay đổi tần số allele.\nDT10 là giống lúa được chọn tạo bằng phương pháp...\nChọn ngẫu nhiên một người trong số 10000 người nói trên.\nCâu 2. Giống lúa được chọn tạo\nĐáp án: 4")
            .candidates();
    assertThat(questions.getFirst().content())
        .contains("Chọn lọc tự nhiên", "được chọn tạo bằng phương pháp", "Chọn ngẫu nhiên");
    assertThat(questions.getFirst().shortAnswer()).isNull();
    assertThat(questions.getFirst().unresolved()).contains("answer");
    assertThat(questions.get(1).content()).isEqualTo("Giống lúa được chọn tạo");
    assertThat(questions.get(1).shortAnswer()).isEqualTo("4");
    ExtractedQuestion choice =
        parse("PHẦN I\nCâu 1. Hãy chọn đáp án đúng\nA. Chọn lọc\tB. Hai\tC. Ba\tD. Bốn\nChọn: B.")
            .candidates()
            .getFirst();
    assertThat(choice.content()).contains("Hãy chọn đáp án đúng");
    assertThat(choice.answerItems().getFirst().content()).isEqualTo("Chọn lọc");
    assertThat(choice.answerItems().get(1).correct()).isTrue();
    assertThat(choice.confidence().get("answer")).isEqualTo(0.95);
    ExtractedQuestion inline =
        parse("Câu 1. Dòng dẫn\nNội dung có chọn\nĐáp án: 2").candidates().getFirst();
    assertThat(inline.content()).contains("Nội dung có chọn");
  }

  @Test
  void documentPagesComeFromMetadataWithoutInventedCandidateLocations() throws Exception {
    try (XWPFDocument doc = new XWPFDocument()) {
      doc.getProperties().getExtendedProperties().getUnderlyingProperties().setPages(7);
      paragraph(doc, "Câu 1. First");
      paragraph(doc, "Câu 2. Second");
      Extraction result = extract(doc);
      assertThat(result.pageCount()).isEqualTo(7);
      assertThat(result.candidates())
          .allSatisfy(
              q -> {
                assertThat(q.pageStart()).isNull();
                assertThat(q.pageEnd()).isNull();
              });
    }
    Extraction unknown = parse("Câu 1. No page information");
    assertThat(unknown.pageCount()).isNull();
    assertThat(unknown.candidates().getFirst().pageStart()).isNull();
  }

  @Test
  void tableMathIsInlineWhileStandaloneBodyMathUsesDisplayMode() throws Exception {
    try (XWPFDocument doc = new XWPFDocument()) {
      paragraph(doc, "Câu 1. Table");
      XWPFTable table = doc.createTable(1, 1);
      appendMath(
          table.getRow(0).getCell(0).getParagraphs().getFirst(), "<m:r><m:t>[10;20)</m:t></m:r>");
      XWPFParagraph formula = doc.createParagraph();
      appendMath(formula, "<m:r><m:t>x</m:t></m:r>");
      String content = extract(doc).candidates().getFirst().content();
      assertThat(content).contains("| $[10;20)$ |", "$$x$$").doesNotContain("$$[10;20)$$");
    }
  }

  @Test
  void tooManyImagesHasItsOwnErrorCode() throws Exception {
    try (XWPFDocument doc = new XWPFDocument()) {
      DocxMediaExtractor media = new DocxMediaExtractor(doc);
      for (int i = 0; i < 50; i++) media.image("missing-" + i);
      assertThatThrownBy(() -> media.image("missing-50"))
          .isInstanceOfSatisfying(
              QuestionImportException.class,
              e -> assertThat(e.code()).isEqualTo("TOO_MANY_IMAGES"));
    }
  }

  @Test
  void keepsMathInPlaceAndTracksPageBreaks() throws Exception {
    try (XWPFDocument doc = new XWPFDocument()) {
      XWPFParagraph p = doc.createParagraph();
      p.createRun().setText("Câu 1. Before ");
      appendMath(
          p,
          "<m:f><m:num><m:r><m:t>x</m:t></m:r></m:num><m:den><m:r><m:t>2</m:t></m:r></m:den></m:f>");
      p.createRun().setText(" after");
      p.createRun().addBreak(BreakType.PAGE);
      p.createRun().setText("next page");
      Extraction result = extract(doc);
      assertThat(result.candidates().getFirst().content()).contains("Before $\\frac{x}{2}$ after");
      assertThat(result.pageCount()).isEqualTo(2);
      assertThat(result.candidates().getFirst().pageEnd()).isEqualTo(2);
    }
  }

  @Test
  void rejectsPdfUnsafeArchivesAndEmptyDocuments() throws Exception {
    assertThatThrownBy(() -> extractor.extract("%PDF-".getBytes(), "a.pdf", "application/pdf"))
        .isInstanceOfSatisfying(
            QuestionImportException.class,
            e -> assertThat(e.code()).isEqualTo("UNSUPPORTED_FORMAT"));
    assertThatThrownBy(() -> parse("No questions"))
        .isInstanceOfSatisfying(
            QuestionImportException.class,
            e -> assertThat(e.code()).isEqualTo("NO_QUESTIONS_FOUND"));
    try (ByteArrayOutputStream out = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(out)) {
      zip.putNextEntry(new ZipEntry("../evil"));
      zip.closeEntry();
      zip.finish();
      assertThatThrownBy(
              () -> extractor.extract(out.toByteArray(), "a.docx", DocxQuestionExtractor.DOCX))
          .isInstanceOfSatisfying(
              QuestionImportException.class, e -> assertThat(e.code()).isEqualTo("ARCHIVE_UNSAFE"));
    }
  }

  @Test
  void unsupportedImageAndMathStayVisibleAndUnresolved() throws Exception {
    try (XWPFDocument doc = new XWPFDocument()) {
      XWPFParagraph p = doc.createParagraph();
      p.createRun().setText("Câu 1. Image ");
      p.createRun()
          .addPicture(
              new ByteArrayInputStream(new byte[] {1, 2, 3}),
              Document.PICTURE_TYPE_EMF,
              "a.emf",
              100,
              100);
      appendMath(p, "<m:unknown><m:r><m:t>x</m:t></m:r></m:unknown>");
      ExtractedQuestion a = extract(doc).candidates().getFirst();
      assertThat(a.content()).contains("[Hình không hỗ trợ]", "x");
      assertThat(a.unresolved()).contains("mediaFormula");
    }
  }

  @Test
  @EnabledIfEnvironmentVariable(named = "TM_IMPORT_GOLDEN_DIR", matches = ".+")
  void goldenThptDocuments() throws Exception {
    Path dir = Path.of(System.getenv("TM_IMPORT_GOLDEN_DIR"));
    for (String match : List.of("0108", "Sinh học")) {
      Path path;
      try (Stream<Path> files = Files.list(dir)) {
        path =
            files
                .filter(
                    p ->
                        p.getFileName().toString().contains(match)
                            && p.toString().endsWith(".docx"))
                .findFirst()
                .orElseThrow();
      }
      Extraction result =
          extractor.extract(
              Files.readAllBytes(path), path.getFileName().toString(), DocxQuestionExtractor.DOCX);
      boolean math = match.equals("0108");
      assertThat(result.candidates()).hasSize(math ? 22 : 27);
      assertThat(result.candidates())
          .filteredOn(q -> q.type() == QuestionType.MULTIPLE_CHOICE)
          .hasSize(math ? 12 : 18);
      assertThat(result.candidates())
          .filteredOn(q -> q.type() == QuestionType.TRUE_FALSE)
          .hasSize(4);
      assertThat(result.candidates())
          .filteredOn(q -> q.type() == QuestionType.SHORT_ANSWER)
          .hasSize(math ? 6 : 5);
      assertThat(result.candidates()).noneMatch(q -> q.type() == null);
      assertThat(result.pageCount()).isEqualTo(2);
      assertThat(result.candidates())
          .allSatisfy(
              q -> {
                assertThat(q.pageStart()).isNull();
                assertThat(q.pageEnd()).isNull();
                assertThat(q.content()).isNotBlank();
              });
      if (math) {
        assertThat(result.candidates().get(13).content())
            .contains("Chọn ngẫu nhiên một người trong số 10000 người nói trên.");
        assertThat(result.candidates().get(6).content()).doesNotContain("$$");
      } else {
        assertThat(result.candidates().get(12).content()).contains("Chọn lọc tự nhiên");
        assertThat(result.candidates().get(22).content())
            .contains("DT10 là giống lúa được", "chọn", "tạo bằng phương pháp");
        assertThat(result.candidates().get(22).shortAnswer())
            .satisfies(a -> assertThat(a == null || a.matches("-?\\d+(,\\d+)?")).isTrue());
      }

      assertThat(result.media()).hasSize(5);
      assertThat(result.subject()).isEqualTo(math ? "toan-12" : "sinh-12");
      assertThat(result.candidates())
          .allSatisfy(q -> assertThat(q.confidence().get("subject")).isEqualTo(0.9));
      if (!math) {
        assertThat(result.media().values()).anyMatch(m -> m.contentType().equals("image/jpeg"));
        assertThat(result.candidates().get(2).answerItems()).hasSize(4);
      } else
        try (XWPFDocument doc = new XWPFDocument(Files.newInputStream(path))) {
          DocxMediaExtractor media = new DocxMediaExtractor(doc);
          List<Block> blocks = new DocxBlockReader(media).read(doc);
          List<Paragraph> paragraphs =
              blocks.stream()
                  .flatMap(
                      b ->
                          b instanceof Paragraph p
                              ? Stream.of(p)
                              : ((Table) b).rows().stream().flatMap(Collection::stream))
                  .toList();
          assertThat(
                  paragraphs.stream()
                      .flatMap(p -> p.inlines().stream())
                      .filter(i -> i.text().startsWith("$"))
                      .count())
              .isEqualTo(155);
          assertThat(
                  paragraphs.stream()
                      .flatMap(p -> p.inlines().stream())
                      .filter(i -> i.text().startsWith("$")))
              .allMatch(Inline::supported);
          assertThat(paragraphs.stream().flatMap(p -> p.inlines().stream()))
              .anyMatch(i -> i.text().contains("\\log_{3}\\left(3x\\right)=2"));
        }
    }
  }

  static void appendMath(XWPFParagraph p, String xml) throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setNamespaceAware(true);
    Element node =
        factory
            .newDocumentBuilder()
            .parse(
                new ByteArrayInputStream(
                    ("<m:oMath xmlns:m=\"http://schemas.openxmlformats.org/officeDocument/2006/math\">"
                            + xml
                            + "</m:oMath>")
                        .getBytes(StandardCharsets.UTF_8)))
            .getDocumentElement();
    Node parent = p.getCTP().getDomNode();
    parent.appendChild(parent.getOwnerDocument().importNode(node, true));
  }

  static void paragraph(XWPFDocument doc, String text) {
    doc.createParagraph().createRun().setText(text);
  }

  public static byte[] docx(String text) throws IOException {
    try (XWPFDocument doc = new XWPFDocument()) {
      for (String line : text.split("\n")) paragraph(doc, line);
      return bytes(doc);
    }
  }

  static byte[] bytes(XWPFDocument doc) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    doc.write(out);
    return out.toByteArray();
  }

  Extraction extract(XWPFDocument doc) throws IOException {
    return extractor.extract(bytes(doc), "test.docx", DocxQuestionExtractor.DOCX);
  }

  Extraction parse(String text) throws IOException {
    return extractor.extract(docx(text), "test.docx", DocxQuestionExtractor.DOCX);
  }
}
