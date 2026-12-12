package com.ems.teachmate.marketplace.presentation.controller;

import com.ems.teachmate.marketplace.application.port.in.QuestionPackCatalog;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackCatalog.CatalogPage;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackCatalog.Detail;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackCatalog.Filters;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackCatalog.FullContent;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${teachmate.api.prefix}/marketplace/question-packs")
@PreAuthorize("hasRole('TEACHER')")
@RequiredArgsConstructor
public class QuestionPackCatalogController {
  private final QuestionPackCatalog catalog;

  @GetMapping
  ResponseEntity<CatalogPage> browse(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(required = false) String subject,
      @RequestParam(required = false) String grade,
      @RequestParam(required = false) String coverage,
      @RequestParam(required = false) Long minPrice,
      @RequestParam(required = false) Long maxPrice,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(
            catalog.browse(
                tenant, new Filters(subject, grade, coverage, minPrice, maxPrice), page, size));
  }

  @GetMapping("/{packId}")
  ResponseEntity<Detail> detail(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID packId) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(catalog.detail(tenant, packId));
  }

  @GetMapping("/licensed/{packId}/content")
  ResponseEntity<FullContent> fullContent(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID packId) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(catalog.fullContent(tenant, packId));
  }
}
