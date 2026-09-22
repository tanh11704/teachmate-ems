package com.ems.teachmate.classroom.presentation.controller;

import com.ems.teachmate.classroom.application.command.CreateClassroomCommand;
import com.ems.teachmate.classroom.application.port.in.ClassroomUseCase;
import com.ems.teachmate.classroom.application.query.ClassroomView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/classrooms")
@RequiredArgsConstructor
public class ClassroomController {
  private final ClassroomUseCase classrooms;

  @GetMapping
  @PreAuthorize("hasAuthority('PERMISSION_CLASSROOM_READ')")
  List<ClassroomView> findByWorkspace(
      @AuthenticationPrincipal Jwt jwt, @RequestParam UUID workspaceId) {
    return classrooms.findByWorkspace(UUID.fromString(jwt.getSubject()), workspaceId);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('PERMISSION_CLASSROOM_MANAGE')")
  ClassroomView create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateRequest request) {
    return classrooms.create(
        new CreateClassroomCommand(
            UUID.fromString(jwt.getSubject()),
            request.workspaceId(),
            request.name(),
            request.subject(),
            request.gradeLevel()));
  }

  record CreateRequest(
      @NotNull UUID workspaceId,
      @NotBlank @Size(max = 160) String name,
      @NotBlank @Size(max = 120) String subject,
      @Size(max = 80) String gradeLevel) {}
}
