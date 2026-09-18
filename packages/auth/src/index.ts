export type AuthSession = {
  accessToken: string;
  expiresAt: number;
};

export const isSessionValid = (session?: AuthSession): session is AuthSession =>
  Boolean(session && session.expiresAt > Date.now());
