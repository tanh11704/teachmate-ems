export type UserRole = "TEACHER" | "STUDENT" | "PARENT" | "ORG_ADMIN" | "PLATFORM_ADMIN";

export type AuthenticatedUser = {
  id: string;
  displayName: string;
  roles: UserRole[];
};
