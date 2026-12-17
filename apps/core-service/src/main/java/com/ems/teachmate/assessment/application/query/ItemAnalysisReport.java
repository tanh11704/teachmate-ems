package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.BlueprintLevel;
import com.ems.teachmate.assessment.domain.service.ItemAnalysis;
import java.util.List;
import java.util.UUID;

public record ItemAnalysisReport(
    UUID assessmentId,
    UUID publicationId,
    int revisionNumber,
    String title,
    DataSourceStatus dataSourceStatus,
    ItemAnalysis.Result statistics,
    BlueprintCoverage blueprintCoverage) {
  public enum DataSourceStatus {
    CONNECTED,
    NOT_CONNECTED
  }

  public record BlueprintCoverage(int blueprintVersion, List<Cell> cells) {
    public BlueprintCoverage {
      cells = List.copyOf(cells);
    }
  }

  public record Cell(
      int position,
      UUID conceptId,
      String conceptLabel,
      BlueprintLevel cognitiveLevel,
      int requestedCount,
      int publishedCount) {}
}
