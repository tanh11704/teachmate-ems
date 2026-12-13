package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.application.query.ItemAnalysisReport;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface ReadItemAnalysis {
  ItemAnalysisReport get(TenantContext tenant, UUID assessmentId, UUID publicationId);
}
