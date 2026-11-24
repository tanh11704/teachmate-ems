package com.ems.teachmate.subscription.presentation.controller;

import com.ems.teachmate.subscription.application.command.ReviseActiveStudentSnapshotCommand;
import com.ems.teachmate.subscription.application.port.in.ActiveStudentMeterUseCase;
import com.ems.teachmate.subscription.presentation.mapper.ActiveStudentMeterMapper;
import com.ems.teachmate.subscription.presentation.mapper.ActiveStudentMeterMapper.Month;
import com.ems.teachmate.subscription.presentation.mapper.ActiveStudentMeterMapper.MonthList;
import com.ems.teachmate.subscription.presentation.mapper.ActiveStudentMeterMapper.Page;
import com.ems.teachmate.subscription.presentation.mapper.ActiveStudentMeterMapper.Reconciliation;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.beans.PropertyEditorSupport;
import java.time.YearMonth;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/subscription")
@PreAuthorize("hasAuthority('PERMISSION_SYSTEM_MANAGE')")
public class ActiveStudentMeterAdminController {
  private static final Pattern MONTH = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");
  private final ActiveStudentMeterUseCase service;
  private final ActiveStudentMeterMapper mapper;

  public ActiveStudentMeterAdminController(
      ActiveStudentMeterUseCase service, ActiveStudentMeterMapper mapper) {
    this.service = service;
    this.mapper = mapper;
  }

  @InitBinder
  void bindMonths(WebDataBinder binder) {
    binder.registerCustomEditor(
        YearMonth.class,
        new PropertyEditorSupport() {
          @Override
          public void setAsText(String value) {
            if (!MONTH.matcher(value).matches()) {
              throw new IllegalArgumentException("Tháng phải có định dạng yyyy-MM.");
            }
            setValue(YearMonth.parse(value));
          }
        });
  }

  @GetMapping("/workspaces/{workspaceId}/active-students")
  MonthList months(
      @PathVariable UUID workspaceId, @RequestParam YearMonth from, @RequestParam YearMonth to) {
    return new MonthList(
        service.months(workspaceId, from, to).stream().map(mapper::month).toList());
  }

  @GetMapping("/workspaces/{workspaceId}/active-students/{month}/students")
  Page students(
      @PathVariable UUID workspaceId,
      @PathVariable YearMonth month,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "" + ActiveStudentMeterUseCase.DEFAULT_PAGE_SIZE) int size) {
    return mapper.page(service.students(workspaceId, month, page, size));
  }

  @GetMapping("/workspaces/{workspaceId}/active-students/{month}/reconciliation")
  Reconciliation reconcile(@PathVariable UUID workspaceId, @PathVariable YearMonth month) {
    return mapper.reconciliation(service.reconcile(workspaceId, month));
  }

  @PostMapping("/workspaces/{workspaceId}/active-students/{month}/revisions")
  @ResponseStatus(HttpStatus.CREATED)
  Month revise(
      @PathVariable UUID workspaceId,
      @PathVariable YearMonth month,
      @Valid @RequestBody RevisionRequest body,
      @AuthenticationPrincipal Jwt jwt) {
    return mapper.month(
        service.revise(
            new ReviseActiveStudentSnapshotCommand(
                workspaceId,
                month,
                body.expectedRevision(),
                body.reason(),
                UUID.fromString(jwt.getSubject()))));
  }

  public record RevisionRequest(
      @NotNull @Min(0) Integer expectedRevision, @NotBlank @Size(max = 500) String reason) {
    @JsonAnySetter
    public void rejectUnknownField(String field, Object value) {
      throw new IllegalArgumentException("Trường yêu cầu không được hỗ trợ.");
    }
  }
}
