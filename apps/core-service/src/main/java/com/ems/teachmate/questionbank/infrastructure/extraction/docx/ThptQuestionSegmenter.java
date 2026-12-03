package com.ems.teachmate.questionbank.infrastructure.extraction.docx;

import static com.ems.teachmate.questionbank.infrastructure.extraction.docx.DocxBlockReader.*;

import com.ems.teachmate.questionbank.domain.exception.QuestionImportException;
import com.ems.teachmate.questionbank.domain.model.*;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.Map.Entry;
import java.util.regex.*;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

public final class ThptQuestionSegmenter {
  private static final Pattern QUESTION = Pattern.compile("(?iu)^\\s*Câu\\s+(\\d+)[.:]\\s*");
  private static final Pattern SECTION = Pattern.compile("(?iu)^\\s*PHẦN\\s+(III|II|I|[123])\\b.*");
  private static final Pattern OPTION =
      Pattern.compile("(?<!\\S)([A-D])[.)][ \\u00a0]*|(?<!\\S)([a-d])\\)[ \\u00a0]*");
  private static final Pattern ANSWER =
      Pattern.compile(
          "(?imu)^\\h*(?:Đáp án\\h*[:：]\\h*(.+)|Chọn\\h*[:：]?\\h*([A-D])\\h*\\.?\\h*$)");
  private static final Pattern SHARED =
      Pattern.compile("(?iu)trả lời (?:các )?câu (\\d+)\\s*(?:–|-|đến)\\s*(\\d+)");
  private static final Pattern KEY =
      Pattern.compile(
          "(?iu)(\\d+)\\s*[.:-]\\s*((?:[a-d]\\)\\s*[ĐS]\\s*){4}|[ĐS]{4}|[A-D]|-?\\d+(?:[.,]\\d+)?)\\b");

  private static class Draft {
    int number, ordinal;
    Integer start, end;
    String section, answer, guide = "";
    StringBuilder content = new StringBuilder();
    Map<String, StringBuilder> items = new LinkedHashMap<>();
    Map<String, Set<Style>> styles = new HashMap<>();
    String active;
    boolean media = true, shared = false, duplicateLabel = false, tf = false, solution = false;
  }

  public record Result(List<ExtractedQuestion> candidates, String subject) {}

  public Result segment(List<Block> blocks) {
    String subject = subject(blocks);
    ArrayList<Draft> drafts = new ArrayList<Draft>();
    Draft current = null;
    String section = null;
    String passage = null;
    int from = 0, to = 0;
    boolean collectingPassage = false;
    boolean answerTable = false;
    HashMap<String, String> keys = new HashMap<String, String>();
    String answerSection = "I";
    for (Block block : blocks) {
      if (block instanceof Table table && answerTable) {
        readAnswerTable(table, answerSection, keys);
        continue;
      }
      List<Paragraph> paragraphs =
          block instanceof Paragraph p
              ? List.of(p)
              : List.of(
                  new Paragraph(
                      List.of(
                          new Inline(
                              block.text(),
                              new Style(false, false, null, false),
                              ((Table) block)
                                  .rows().stream()
                                      .flatMap(Collection::stream)
                                      .flatMap(cell -> cell.inlines().stream())
                                      .allMatch(Inline::supported))),
                      block.pageIndex(),
                      block.pageEnd()));
      for (Paragraph paragraph : paragraphs) {
        String text = paragraph.text().trim();
        if (text.isBlank()) continue;
        if (text.matches("(?iu)^(?:BẢNG\\s+)?ĐÁP ÁN\\s*[:：]?\\s*$")) {
          answerTable = true;
          current = null;
          continue;
        }
        if (answerTable) {
          Matcher sm = SECTION.matcher(text);
          if (sm.matches()) {
            answerSection = roman(sm.group(1));
            continue;
          }
          readKeys(text, answerSection, keys);
          continue;
        }
        Matcher qm = QUESTION.matcher(text);
        int offset = paragraph.text().indexOf(text);
        if (qm.find()) {
          collectingPassage = false;
          if (drafts.size() >= 100)
            throw new QuestionImportException("TOO_MANY_QUESTIONS", "Tối đa 100 câu mỗi tệp.");
          current = new Draft();
          current.number = Integer.parseInt(qm.group(1));
          current.ordinal = drafts.size();
          current.section = section;
          current.start = paragraph.pageIndex();
          current.end = paragraph.pageEnd();
          drafts.add(current);
          offset += qm.end();
          text = text.substring(qm.end()).trim();
          offset = paragraph.text().indexOf(text, offset);
        }
        Matcher sm = SECTION.matcher(text);
        if (sm.matches()) {
          section = roman(sm.group(1));
          if (current != null && current.content.isEmpty()) {
            current.section = section;
          }
          continue;
        }
        Matcher shared = SHARED.matcher(text);
        if (shared.find()) {
          collectingPassage = true;
          current = null;
          passage = text;
          from = Integer.parseInt(shared.group(1));
          to = Integer.parseInt(shared.group(2));
          continue;
        }
        if (collectingPassage) {
          passage += "\n" + text;
          continue;
        }
        if (current == null) continue;
        if (passage != null
            && current.number >= from
            && current.number <= to
            && current.content.isEmpty()) {
          current.content.append(passage).append("\n\n");
          current.shared = true;
        }
        current.end = paragraph.pageEnd();
        current.media &= paragraph.inlines().stream().allMatch(Inline::supported);
        if (text.isBlank()) continue;
        Matcher am = ANSWER.matcher(text);
        if (am.find()) {
          current.answer =
              (am.group(1) == null ? am.group(2) : am.group(1))
                  .trim()
                  .replaceFirst("(?iu)^([A-D])[.\\h].*", "$1");
          text = (text.substring(0, am.start()) + text.substring(am.end())).trim();
        }
        if (text.matches("(?iu)^Lời giải.*")) {
          current.solution = true;
          current.guide += text.replaceFirst("(?iu)^Lời giải\\s*[:：]?\\s*", "");
          continue;
        }
        if (current.solution) {
          current.guide += "\n" + text;
          continue;
        }
        if (text.isBlank()) continue;
        ArrayList<int[]> matches = new ArrayList<int[]>();
        ArrayList<String> labels = new ArrayList<String>();
        Matcher om = OPTION.matcher(text);
        while (om.find()) {
          matches.add(new int[] {om.start(), om.end()});
          labels.add(om.group(1) == null ? om.group(2).toUpperCase(Locale.ROOT) : om.group(1));
          if (om.group(2) != null) current.tf = true;
        }
        if (matches.isEmpty()) {
          if (current.active == null) current.content.append(text).append('\n');
          else current.items.get(current.active).append('\n').append(text);
          continue;
        }
        if (matches.getFirst()[0] > 0)
          current.content.append(text, 0, matches.getFirst()[0]).append('\n');
        for (int i = 0; i < matches.size(); i++) {
          int start = matches.get(i)[0],
              end = i + 1 < matches.size() ? matches.get(i + 1)[0] : text.length();
          String label = labels.get(i), value = text.substring(matches.get(i)[1], end).trim();
          if (current.items.containsKey(label) && !current.items.get(label).isEmpty())
            current.duplicateLabel = true;
          if (!current.items.containsKey(label) || current.items.get(label).isEmpty())
            current.items.put(label, new StringBuilder(value));
          else current.items.get(label).append(' ').append(value);
          Set<Style> styles = current.styles.computeIfAbsent(label, k -> new HashSet<>());
          int position = 0;
          for (Inline inline : paragraph.inlines()) {
            int next = position + inline.text().length();
            if (next > offset + start && position < offset + end && !inline.text().isBlank())
              styles.add(inline.style());
            position = next;
          }
          current.active = label;
        }
      }
    }
    ArrayList<ExtractedQuestion> candidates = new ArrayList<ExtractedQuestion>();
    for (Draft d : drafts) {
      if (d.answer == null) d.answer = keys.get(Objects.toString(d.section, "I") + ":" + d.number);
      QuestionType type =
          d.section == null
              ? d.tf && d.items.size() == 4
                  ? QuestionType.TRUE_FALSE
                  : d.items.size() == 4
                      ? QuestionType.MULTIPLE_CHOICE
                      : d.answer != null && numeric(d.answer) ? QuestionType.SHORT_ANSWER : null
              : switch (d.section) {
                case "I" -> QuestionType.MULTIPLE_CHOICE;
                case "II" -> QuestionType.TRUE_FALSE;
                default -> QuestionType.SHORT_ANSWER;
              };
      String formatted = formatAnswer(d);
      boolean hasText = d.answer != null && !d.answer.isBlank();
      String answer = hasText ? d.answer : formatted;
      double answerScore = hasText ? 0.95 : formatted == null ? 0 : 0.6;
      if (hasText && formatted != null && !d.answer.equalsIgnoreCase(formatted)) answerScore = 0.5;
      ArrayList<AnswerItem> items = new ArrayList<AnswerItem>();
      int ai = 0;
      for (Entry<String, StringBuilder> entry : d.items.entrySet()) {
        boolean correct =
            type == QuestionType.TRUE_FALSE
                ? truth(answer, ai)
                : entry.getKey().equalsIgnoreCase(answer);
        items.add(new AnswerItem(entry.getKey(), entry.getValue().toString().trim(), correct));
        ai++;
      }
      boolean options =
          type == QuestionType.SHORT_ANSWER
              || items.size() == 4
                  && !d.duplicateLabel
                  && items.stream().allMatch(i -> !i.content().isBlank());
      if (type == QuestionType.SHORT_ANSWER
          && (!numeric(Objects.toString(answer, "")) || answer.length() > 4)) answerScore = 0;
      if (type == QuestionType.MULTIPLE_CHOICE && (answer == null || !answer.matches("[A-Da-d]")))
        answerScore = 0;
      if (type == QuestionType.TRUE_FALSE
          && (answer == null || !truthValues(answer).matches("(?iu)[ĐSDSTF01]{4}")))
        answerScore = 0;
      if (type == QuestionType.SHORT_ANSWER && answer != null) answer = answer.replace('.', ',');
      LinkedHashMap<String, Double> scores =
          new LinkedHashMap<>(
              ConfidenceScorer.scores(
                  !d.content.isEmpty() && !d.shared,
                  d.section != null,
                  type != null,
                  options,
                  d.media,
                  answerScore));
      scores.put("subject", subject == null ? 0.0 : 0.9);
      List<String> unresolved = ConfidenceScorer.unresolved(scores);
      candidates.add(
          new ExtractedQuestion(
              d.content.toString().trim(),
              type,
              items,
              type == QuestionType.SHORT_ANSWER ? answer : null,
              type == QuestionType.SHORT_ANSWER ? 4 : null,
              d.guide.isBlank() ? null : d.guide,
              subject,
              60,
              null,
              List.of(),
              scores,
              unresolved,
              null,
              null,
              Objects.toString(d.section, "?") + ":" + d.number + ":" + d.ordinal,
              d.section,
              d.start,
              d.end,
              true,
              CandidateStatus.PENDING,
              List.of(),
              null));
    }
    if (candidates.isEmpty())
      throw new QuestionImportException(
          "NO_QUESTIONS_FOUND", "Không tìm thấy câu hỏi có nhãn Câu N.");
    return new Result(candidates, subject);
  }

  private String formatAnswer(Draft d) {
    if ("II".equals(d.section) || d.tf || d.items.size() != 4) return null;
    // A mark is evidence only when one option differs and the other three agree.
    for (String label : d.items.keySet()) {
      Set<Style> own = d.styles.getOrDefault(label, Set.of());
      if (own.stream().noneMatch(Style::marked)) continue;
      List<Set<Style>> others =
          d.items.keySet().stream()
              .filter(k -> !k.equals(label))
              .map(k -> d.styles.getOrDefault(k, Set.of()))
              .toList();
      if (others.get(0).equals(others.get(1))
          && others.get(1).equals(others.get(2))
          && !own.equals(others.get(0))) return label;
    }
    return null;
  }

  private boolean truth(String answer, int index) {
    if (answer == null) return false;
    String s = truthValues(answer);
    return index < s.length()
        && "ĐDT1".contains(s.substring(index, index + 1).toUpperCase(Locale.ROOT));
  }

  private String truthValues(String s) {
    return s.replaceAll("(?iu)[a-d]\\)", "")
        .replaceAll("(?iu)đúng", "Đ")
        .replaceAll("(?iu)sai", "S")
        .replaceAll("(?iu)[^ĐSDSTF01]", "");
  }

  private boolean numeric(String s) {
    return s.matches("-?\\d+(?:[.,]\\d+)?");
  }

  private String roman(String s) {
    return switch (s) {
      case "1" -> "I";
      case "2" -> "II";
      case "3" -> "III";
      default -> s.toUpperCase(Locale.ROOT);
    };
  }

  private void readKeys(String text, String section, Map<String, String> keys) {
    Matcher m = KEY.matcher(text);
    while (m.find()) keys.put(section + ":" + m.group(1), m.group(2));
  }

  private void readAnswerTable(Table t, String section, Map<String, String> keys) {
    if (t.rows().size() == 2) {
      List<Paragraph> a = t.rows().get(0);
      List<Paragraph> b = t.rows().get(1);
      for (int i = 0; i < Math.min(a.size(), b.size()); i++)
        if (a.get(i).text().trim().matches("\\d+"))
          keys.put(section + ":" + a.get(i).text().trim(), b.get(i).text().trim());
    }
    for (List<Paragraph> row : t.rows())
      for (Paragraph cell : row) readKeys(cell.text(), section, keys);
  }

  private String subject(List<Block> blocks) {
    String header = String.join(" ", blocks.stream().limit(3).map(Block::text).toList());
    if (!header.toLowerCase(Locale.ROOT).contains("tốt nghiệp thpt")) return null;
    Matcher m = Pattern.compile("(?iu)MÔN THI\\s*[:：]\\s*([^|\\n]+)").matcher(header);
    if (!m.find()) return null;
    String s = m.group(1).toLowerCase(Locale.ROOT);
    try {
      PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
      ObjectMapper json = new ObjectMapper();
      for (Resource resource : resolver.getResources("classpath*:taxonomy/gdpt-2018/*.json")) {
        try (InputStream input = resource.getInputStream()) {
          JsonNode entry = json.readTree(input).path("subject");
          if (s.startsWith(entry.path("name").asString().toLowerCase(Locale.ROOT)))
            return entry.path("key").asString();
        }
      }
    } catch (IOException ignored) {
      /* Missing seed data never invents a subject. */
    }
    return null;
  }
}
