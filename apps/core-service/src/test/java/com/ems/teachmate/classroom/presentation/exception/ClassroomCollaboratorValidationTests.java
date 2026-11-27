package com.ems.teachmate.classroom.presentation.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.in.ClassroomCollaboratorUseCase;
import com.ems.teachmate.classroom.application.port.in.ClassroomUseCase;
import com.ems.teachmate.classroom.application.query.CollaborationInvitationPage;
import com.ems.teachmate.classroom.presentation.controller.ClassroomCollaboratorController;
import com.ems.teachmate.classroom.presentation.controller.ClassroomController;
import com.ems.teachmate.platform.presentation.IdempotentCreate;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ClassroomCollaboratorValidationTests {
  private final ClassroomCollaboratorUseCase collaborators =
      mock(ClassroomCollaboratorUseCase.class);
  private final ClassroomUseCase classrooms = mock(ClassroomUseCase.class);
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "mapping-test");

  private MockMvc mvc() {
    return MockMvcBuilders.standaloneSetup(
            new ClassroomCollaboratorController(collaborators),
            new ClassroomController(
                mock(IdempotentCreate.class), mock(ClassroomAccess.class), classrooms))
        .addPlaceholderValue("teachmate.api.prefix", "/api/v1")
        .setControllerAdvice(
            new ClassroomCollaboratorValidationHandler(), new ClassroomExceptionHandler())
        .build();
  }

  @Test
  void invalidRoleUsesFieldProblemOnlyForCollaboratorController() throws Exception {
    mvc()
        .perform(
            post("/api/v1/classrooms/" + UUID.randomUUID() + "/collaborators")
                .requestAttr("tenantContext", tenant)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"teacher@example.test\",\"role\":\"OWNER\"}"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.errors[0].field").value("/role"));
    verifyNoInteractions(collaborators, classrooms);
  }

  @Test
  void malformedJsonOnExistingClassroomControllerKeepsDefaultHandling() throws Exception {
    String body =
        mvc()
            .perform(
                post("/api/v1/classrooms")
                    .requestAttr("tenantContext", tenant)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{"))
            .andExpect(status().isBadRequest())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(body).doesNotContain("INVALID_REQUEST", "VALIDATION_ERROR");
    verifyNoInteractions(collaborators, classrooms);
  }

  @Test
  void literalInboxRouteDoesNotBindAsClassroomUuid() throws Exception {
    when(collaborators.inbox(tenant, 0, 20))
        .thenReturn(new CollaborationInvitationPage(List.of(), 0, 20, 0, 0, false));
    mvc()
        .perform(
            get("/api/v1/classrooms/collaboration-invitations")
                .requestAttr("tenantContext", tenant))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isEmpty());
    verify(collaborators).inbox(tenant, 0, 20);
    verifyNoInteractions(classrooms);
  }

  @Test
  void applicationPaginationErrorsKeepTheirFieldPointer() throws Exception {
    when(collaborators.inbox(tenant, 0, 20))
        .thenThrow(
            new com.ems.teachmate.classroom.domain.exception.ClassroomCollaboratorRejectedException(
                "VALIDATION_ERROR", "/page", "Số trang không được âm."));
    mvc()
        .perform(
            get("/api/v1/classrooms/collaboration-invitations")
                .requestAttr("tenantContext", tenant))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.errors[0].field").value("/page"));
  }

  @Test
  void responseDeniedAtMethodSecurityUsesTheWorkspaceAccessProblem() throws Exception {
    UUID id = UUID.randomUUID();
    when(collaborators.accept(tenant, id))
        .thenThrow(
            new org.springframework.security.access.AccessDeniedException(
                "test authorization denial"));
    mvc()
        .perform(
            post("/api/v1/classrooms/collaboration-invitations/" + id + "/accept")
                .requestAttr("tenantContext", tenant))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("TEACHER_WORKSPACE_ACCESS_DENIED"));
  }

  @Test
  void nonResponseAuthorizationDenialsAreMappedExplicitly() throws Exception {
    UUID cls = UUID.randomUUID();
    when(collaborators.list(tenant, cls))
        .thenThrow(new org.springframework.security.access.AccessDeniedException("test denial"));
    mvc()
        .perform(
            get("/api/v1/classrooms/" + cls + "/collaborators")
                .requestAttr("tenantContext", tenant))
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
        .andExpect(jsonPath("$.detail").value("Bạn không có quyền thực hiện thao tác này."));
  }

  @Test
  void collaboratorTimeoutHasItsOwnVietnameseMessageWithoutChangingTheCode() throws Exception {
    UUID cls = UUID.randomUUID();
    when(collaborators.list(tenant, cls))
        .thenThrow(new org.springframework.dao.QueryTimeoutException("test lock timeout"));
    mvc()
        .perform(
            get("/api/v1/classrooms/" + cls + "/collaborators")
                .requestAttr("tenantContext", tenant))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CLASSROOM_JOIN_BUSY"))
        .andExpect(
            jsonPath("$.detail")
                .value(
                    "Lớp học đang xử lý thay đổi cộng tác viên hoặc thành viên. Vui lòng thử lại sau ít giây."));
  }
}
