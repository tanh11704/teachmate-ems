package com.ems.teachmate.curriculum.application.port.in;

import com.ems.teachmate.curriculum.application.command.CreateConceptCommand;
import com.ems.teachmate.curriculum.application.command.ReorderConceptsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateConceptCommand;
import com.ems.teachmate.curriculum.application.query.ConceptView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface ConceptUseCase {
  ConceptView create(CreateConceptCommand command);

  ConceptView update(UpdateConceptCommand command);

  ConceptView archive(TenantContext tenant, UUID conceptId);

  ConceptView restore(TenantContext tenant, UUID conceptId);

  void delete(TenantContext tenant, UUID conceptId);

  List<ConceptView> reorder(ReorderConceptsCommand command);
}
