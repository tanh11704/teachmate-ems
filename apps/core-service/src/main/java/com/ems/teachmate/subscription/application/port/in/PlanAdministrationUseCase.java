package com.ems.teachmate.subscription.application.port.in;

import com.ems.teachmate.subscription.application.command.AssignDefaultPlanCommand;
import com.ems.teachmate.subscription.application.command.CreatePlanCommand;
import com.ems.teachmate.subscription.application.command.SchedulePlanVersionCommand;
import com.ems.teachmate.subscription.application.query.PlanChangeCursor;
import com.ems.teachmate.subscription.application.query.PlanChangePage;
import com.ems.teachmate.subscription.application.query.PlanSummaryView;
import com.ems.teachmate.subscription.domain.model.Plan;
import com.ems.teachmate.subscription.domain.model.PlanCode;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import java.util.List;
import java.util.Map;

public interface PlanAdministrationUseCase {
  List<PlanSummaryView> summaries();

  PlanChangePage changes(PlanCode planCode, int limit, PlanChangeCursor cursor);

  List<Plan> plans();

  Plan plan(PlanCode code);

  Plan createPlan(CreatePlanCommand command);

  Plan scheduleVersion(SchedulePlanVersionCommand command);

  Map<SubscriberKind, PlanCode> defaults();

  void assignDefault(AssignDefaultPlanCommand command);
}
