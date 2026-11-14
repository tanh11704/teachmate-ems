package com.ems.teachmate.assessment.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Selection is stable in saved cell order, including deduplication across cells. */
public final class BlueprintSelector {
  public static final String ALGORITHM = "SEEDED_SHUFFLE_V1";

  public Selection select(List<BlueprintCell> cells, List<List<CandidateRef>> pools, long seed) {
    checkSize(cells, pools);
    Random random = new Random(seed);
    Set<UUID> used = new HashSet<>();
    List<SelectedItem> items = new ArrayList<>();
    List<CellCoverage> coverage = new ArrayList<>();
    for (int c = 0; c < cells.size(); c++) {
      List<CandidateRef> pool = sorted(pools.get(c));
      int available = pool.size();
      pool.removeIf(ref -> used.contains(ref.questionId()));
      int selected = Math.min(cells.get(c).questionCount(), pool.size());
      for (int i = 0; i < selected; i++) {
        int j = i + random.nextInt(pool.size() - i);
        CandidateRef temporary = pool.get(i);
        pool.set(i, pool.get(j));
        pool.set(j, temporary);
        CandidateRef ref = pool.get(i);
        used.add(ref.questionId());
        items.add(new SelectedItem(c + 1, ref));
      }
      coverage.add(
          new CellCoverage(
              cells.get(c).questionCount(),
              available,
              selected,
              cells.get(c).questionCount() - selected));
    }
    return new Selection(items, coverage);
  }

  private static void checkSize(List<BlueprintCell> cells, List<List<CandidateRef>> pools) {
    if (cells.size() != pools.size())
      throw new IllegalArgumentException("Mỗi ô cần một tập ứng viên.");
  }

  private static List<CandidateRef> sorted(List<CandidateRef> pool) {
    List<CandidateRef> sorted = new ArrayList<>(pool);
    sorted.sort(Comparator.comparing(CandidateRef::questionId));
    Set<UUID> seen = new HashSet<>();
    for (CandidateRef ref : sorted)
      if (!seen.add(ref.questionId()))
        throw new IllegalArgumentException("Ứng viên không được trùng câu hỏi.");
    return sorted;
  }

  public static String fingerprint(
      int blueprintVersion, long seed, List<BlueprintCell> cells, List<List<CandidateRef>> pools) {
    checkSize(cells, pools);
    StringBuilder canonical =
        new StringBuilder(ALGORITHM)
            .append('\n')
            .append(blueprintVersion)
            .append('\n')
            .append(seed)
            .append('\n');
    for (int i = 0; i < cells.size(); i++) {
      BlueprintCell cell = cells.get(i);
      canonical
          .append(i + 1)
          .append('|')
          .append(cell.conceptId())
          .append('|')
          .append(cell.level().name())
          .append('|')
          .append(cell.questionCount())
          .append('\n');
      for (CandidateRef ref : sorted(pools.get(i)))
        canonical.append(ref.questionId()).append('|').append(ref.version()).append('\n');
      canonical.append(";\n");
    }
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new AssertionError("SHA-256 phải có trong JDK", exception);
    }
  }

  public record CandidateRef(UUID questionId, int version) {
    public CandidateRef {
      Objects.requireNonNull(questionId);
      if (version < 1) throw new IllegalArgumentException("Phiên bản câu hỏi không hợp lệ.");
    }
  }

  public record SelectedItem(int cellPosition, CandidateRef ref) {}

  public record CellCoverage(int requested, int available, int selected, int shortfall) {}

  public record Selection(List<SelectedItem> items, List<CellCoverage> cells) {
    public Selection {
      items = List.copyOf(items);
      cells = List.copyOf(cells);
    }

    public int shortfall() {
      return cells.stream().mapToInt(CellCoverage::shortfall).sum();
    }
  }
}
