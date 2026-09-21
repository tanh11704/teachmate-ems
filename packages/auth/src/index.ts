export type AuthSession = {
  accessToken: string;
  expiresAt: number;
};

export const isSessionValid = (session?: AuthSession): session is AuthSession =>
  Boolean(session && session.expiresAt > Date.now());

export type Workspace = "TEACHER" | "STUDENT" | "PARENT";
export type AuthUser = { id: string; email: string; workspace: Workspace };
export type LoginSession = { accessToken: string; expiresAt: string; user: AuthUser };
export type AuthMode = "login" | "register";

export async function requestSession(
  baseUrl: string,
  mode: AuthMode,
  credentials: { email: string; password: string; workspace: Workspace },
): Promise<LoginSession> {
  let response: Response;
  try {
    response = await fetch(`${baseUrl}/api/v1/auth/${mode}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(credentials),
    });
  } catch {
    throw new Error("Không thể kết nối máy chủ. Vui lòng thử lại.");
  }
  if (!response.ok) {
    if (response.status === 401)
      throw new Error("Email hoặc mật khẩu không đúng cho không gian này.");
    if (response.status === 409) throw new Error("Không thể tạo tài khoản với email này.");
    if (response.status === 422)
      throw new Error("Thông tin chưa hợp lệ. Mật khẩu cần ít nhất 12 ký tự.");
    throw new Error("Không thể xác thực lúc này. Vui lòng thử lại.");
  }
  const session = (await response.json()) as LoginSession;
  if (session.user.workspace !== credentials.workspace)
    throw new Error("Không gian tài khoản không khớp.");
  return session;
}

export async function requestGoogleSession(
  baseUrl: string,
  credential: string,
  workspace: Workspace,
): Promise<LoginSession> {
  const response = await fetch(`${baseUrl}/api/v1/auth/google`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ credential, workspace }),
  });
  if (!response.ok) throw new Error("Không thể đăng nhập bằng Google.");
  return (await response.json()) as LoginSession;
}
