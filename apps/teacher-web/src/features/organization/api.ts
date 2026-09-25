import type { LoginSession } from "@teachmate/auth";
import { requestApi } from "@teachmate/api-client";

export type OrganizationProfile = {
  id: string;
  name: string;
  slug: string;
  description: string | null;
  contactEmail: string | null;
  phone: string | null;
  website: string | null;
  address: string | null;
  logoMediaId: string | null;
  logoUrl: string;
  createdAt: string;
  updatedAt: string;
};

export type OrganizationProfileInput = Pick<
  OrganizationProfile,
  "name" | "slug" | "description" | "contactEmail" | "phone" | "website" | "address" | "logoMediaId"
>;

export function createOrganization(
  baseUrl: string,
  session: LoginSession,
  input: OrganizationProfileInput,
) {
  return requestApi<OrganizationProfile>(baseUrl, "/api/v1/organizations", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "Content-Type": "application/json",
      "Idempotency-Key": crypto.randomUUID(),
    },
    body: JSON.stringify(input),
  });
}

export function getOrganization(baseUrl: string, session: LoginSession, workspaceId: string) {
  return requestApi<OrganizationProfile>(baseUrl, "/api/v1/organizations/current", {
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "X-Tenant-Id": workspaceId,
    },
  });
}

export function updateOrganization(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  input: OrganizationProfileInput,
) {
  return requestApi<OrganizationProfile>(baseUrl, "/api/v1/organizations/current", {
    method: "PUT",
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "Content-Type": "application/json",
      "X-Tenant-Id": workspaceId,
    },
    body: JSON.stringify(input),
  });
}
