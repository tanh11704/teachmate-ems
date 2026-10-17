package com.ems.teachmate.organization.presentation.controller;

import com.ems.teachmate.media.application.port.in.ProfileMediaUseCase;
import com.ems.teachmate.media.domain.model.MediaPurpose;
import com.ems.teachmate.organization.application.command.OrganizationProfileCommand;
import com.ems.teachmate.organization.application.port.in.OrganizationUseCase;
import com.ems.teachmate.organization.application.query.OrganizationView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/organizations")
@RequiredArgsConstructor
public class OrganizationController {
  private final OrganizationUseCase organizations;
  private final ProfileMediaUseCase profileMedia;

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('TEACHER', 'ORG_OWNER', 'ORG_MANAGER')")
  OrganizationView create(
      JwtAuthenticationToken authentication, @Valid @RequestBody ProfileRequest request) {
    UUID accountId = UUID.fromString(authentication.getName());
    validateLogo(accountId, null, request.logoMediaId());
    return organizations.create(accountId, request.toCommand());
  }

  @GetMapping("/current")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ORGANIZATION_READ')")
  OrganizationView get(@RequestAttribute("tenantContext") TenantContext tenant) {
    return organizations.get(tenant);
  }

  @PutMapping("/current")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'ORGANIZATION_MANAGE')")
  OrganizationView update(
      JwtAuthenticationToken authentication,
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody ProfileRequest request) {
    OrganizationView current = organizations.get(tenant);
    if (!java.util.Objects.equals(current.logoMediaId(), request.logoMediaId()))
      validateLogo(
          UUID.fromString(authentication.getName()), tenant.tenantId(), request.logoMediaId());
    return organizations.update(tenant, request.toCommand());
  }

  private void validateLogo(UUID accountId, UUID workspaceId, UUID mediaId) {
    if (mediaId != null)
      profileMedia.requireAssignable(
          accountId, workspaceId, mediaId, MediaPurpose.ORGANIZATION_LOGO);
  }

  record ProfileRequest(
      @NotBlank @Size(max = 160) String name,
      @NotBlank @Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*") @Size(max = 80) String slug,
      @Size(max = 1000) String description,
      @Email @Size(max = 254) String contactEmail,
      @Pattern(regexp = "^$|^[0-9+(). -]{7,32}$") String phone,
      @Pattern(regexp = "^$|^https://.+") @Size(max = 512) String website,
      @Size(max = 500) String address,
      UUID logoMediaId) {
    OrganizationProfileCommand toCommand() {
      return new OrganizationProfileCommand(
          name, slug, description, contactEmail, phone, website, address, logoMediaId);
    }
  }
}
