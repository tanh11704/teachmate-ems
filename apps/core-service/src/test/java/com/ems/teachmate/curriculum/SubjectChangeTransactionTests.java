package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

import com.ems.teachmate.curriculum.application.command.SaveSubjectCommand;
import com.ems.teachmate.curriculum.application.port.in.SubjectUseCase;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.query.SubjectView;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

class SubjectChangeTransactionTests extends CurriculumApiTestSupport {
  @Autowired SubjectUseCase service;
  @Autowired SubjectStore subjects;
  @MockitoSpyBean CurriculumChangeStore changes;

  @ParameterizedTest
  @ValueSource(strings = {"create", "update", "archive"})
  void rollsBackBothSubjectAndHistoryWhenAppendingFails(String operation) throws Exception {
    Account teacher = register("TEACHING");
    TenantContext tenant =
        new TenantContext(teacher.workspaceId(), teacher.accountId(), "subject-rollback-test");
    SubjectView original =
        service.create(new SaveSubjectCommand(tenant, null, "Toán", "Lớp 10", null));
    Subject before = subjects.findById(tenant, original.id()).orElseThrow();
    List<CurriculumChange> history = changes.findBySubject(tenant, original.id(), 0, 20).items();
    assertThat(history).hasSize(1);
    DataIntegrityViolationException failure =
        new DataIntegrityViolationException("Simulated change log failure");
    doAnswer(
            call -> {
              call.callRealMethod();
              List<CurriculumChange> appended = call.getArgument(1);
              assertThat(changes.findByNode(tenant, appended.getFirst().nodeId(), 0, 20).items())
                  .extracting(CurriculumChange::id)
                  .contains(appended.getFirst().id());
              throw failure;
            })
        .when(changes)
        .append(eq(tenant), anyList());

    assertThatThrownBy(
            () -> {
              switch (operation) {
                case "create" ->
                    service.create(new SaveSubjectCommand(tenant, null, "Vật lí", "Lớp 10", null));
                case "update" ->
                    service.update(
                        new SaveSubjectCommand(tenant, original.id(), "Đại số", "Lớp 11", null));
                case "archive" -> service.archive(tenant, original.id());
                default -> throw new AssertionError(operation);
              }
            })
        .isSameAs(failure);
    assertThat(subjects.findAll(tenant, null, null, null)).containsExactly(before);
    assertThat(changes.findBySubject(tenant, original.id(), 0, 20).items())
        .containsExactlyElementsOf(history);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM curriculum.change_log WHERE workspace_id = ?",
                Long.class,
                tenant.tenantId()))
        .isEqualTo(1L);
  }
}
