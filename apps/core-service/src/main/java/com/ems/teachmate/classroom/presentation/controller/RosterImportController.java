package com.ems.teachmate.classroom.presentation.controller;

import com.ems.teachmate.classroom.application.command.RosterImportRowInput;
import com.ems.teachmate.classroom.application.port.in.RosterImportUseCase;
import com.ems.teachmate.classroom.application.query.RosterImportPreview;
import com.ems.teachmate.classroom.application.query.RosterImportReport;
import com.ems.teachmate.platform.upload.CsvUploadValidator;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("${teachmate.api.prefix}/classrooms")
public class RosterImportController {
  private final RosterImportUseCase imports;
  private final CsvUploadValidator validator;
  private final long maxBytes;

  public RosterImportController(
      RosterImportUseCase imports,
      CsvUploadValidator validator,
      @Value("${teachmate.classroom.roster-import.max-bytes:1048576}") long maxBytes) {
    this.imports = imports;
    this.validator = validator;
    this.maxBytes = maxBytes;
  }

  @PostMapping(
      path = "/{classroomId}/roster-imports/preview",
      consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_MANAGE')")
  RosterImportPreview preview(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @RequestParam MultipartFile file,
      @RequestParam(required = false) String emailColumn) {
    String csv = validator.validate(file, maxBytes);
    return imports.preview(tenant, classroomId, file.getOriginalFilename(), csv, emailColumn);
  }

  @PostMapping("/{classroomId}/roster-imports")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_MANAGE')")
  RosterImportReport commit(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID classroomId,
      @Valid @RequestBody ImportRequest request) {
    return imports.commit(
        tenant,
        classroomId,
        request.rows().stream()
            .map(row -> new RosterImportRowInput(row.rowNumber(), row.email()))
            .toList());
  }

  record ImportRequest(@NotNull @Size(min = 1) List<@NotNull @Valid RowRequest> rows) {}

  record RowRequest(@Min(1) int rowNumber, @NotNull @Size(max = 254) String email) {}
}
