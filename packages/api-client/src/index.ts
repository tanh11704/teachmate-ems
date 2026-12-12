export type ApiMeta = { timestamp: string; correlationId?: string };
export type ApiEnvelope<T> = {
  success: true;
  code: string;
  message: string;
  data: T;
  meta: ApiMeta;
};
export type ApiFieldError = { field: string; code: string; message: string };
export type ApiProblem = {
  [extension: string]: unknown;
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  code?: string;
  correlationId?: string;
  errors?: ApiFieldError[];
  retryAfterSeconds?: number;
};

export class ApiError extends Error {
  readonly #problem: ApiProblem;
  readonly status: number;
  readonly code: string;
  readonly correlationId?: string;
  readonly fieldErrors: ApiFieldError[];
  readonly retryAfterSeconds?: number;

  constructor(status: number, problem: ApiProblem) {
    super(problem.detail ?? problem.title ?? "Không thể xử lý yêu cầu. Vui lòng thử lại.");
    this.name = "ApiError";
    this.#problem = problem;
    this.status = status;
    this.code = problem.code ?? "API_ERROR";
    this.correlationId = problem.correlationId;
    this.fieldErrors = problem.errors ?? [];
    this.retryAfterSeconds = problem.retryAfterSeconds;
  }

  get problem(): ApiProblem {
    return this.#problem;
  }
}

export type ApiResult<T> = { data: T; code: string; message: string; meta?: ApiMeta };

const isEnvelope = <T>(value: unknown): value is ApiEnvelope<T> =>
  Boolean(
    value &&
    typeof value === "object" &&
    "success" in value &&
    (value as { success?: unknown }).success === true &&
    "data" in value,
  );

async function requestResponse(baseUrl: string, path: string, init?: RequestInit) {
  try {
    return await fetch(`${baseUrl}${path}`, init);
  } catch {
    throw new ApiError(0, {
      code: "NETWORK_ERROR",
      detail: "Không thể kết nối máy chủ. Vui lòng thử lại.",
    });
  }
}

export async function requestApiResult<T>(
  baseUrl: string,
  path: string,
  init?: RequestInit,
): Promise<ApiResult<T>> {
  const response = await requestResponse(baseUrl, path, init);
  const contentType = response.headers.get("content-type") ?? "";
  const body = contentType.includes("json") ? ((await response.json()) as unknown) : undefined;
  if (!response.ok) throw new ApiError(response.status, (body ?? {}) as ApiProblem);
  if (response.status === 204) {
    return { data: undefined as T, code: "NO_CONTENT", message: "Yêu cầu đã hoàn tất." };
  }
  if (isEnvelope<T>(body)) {
    return { data: body.data, code: body.code, message: body.message, meta: body.meta };
  }
  return {
    data: body as T,
    code: "LEGACY_RESPONSE",
    message: "Yêu cầu đã được xử lý thành công.",
  };
}

export async function requestApiBlob(baseUrl: string, path: string, init?: RequestInit) {
  const response = await requestResponse(baseUrl, path, init);
  if (!response.ok) {
    const type = response.headers.get("content-type") ?? "";
    throw new ApiError(response.status, type.includes("json") ? await response.json() : {});
  }
  return response.blob();
}

export async function requestApi<T>(baseUrl: string, path: string, init?: RequestInit): Promise<T> {
  return (await requestApiResult<T>(baseUrl, path, init)).data;
}

export type ApiClientOptions = {
  baseUrl: string;
  getAccessToken?: () => string | undefined;
};

export const createApiClient = ({ baseUrl, getAccessToken }: ApiClientOptions) => ({
  get<T>(path: string): Promise<T> {
    const token = getAccessToken?.();
    return requestApi<T>(baseUrl, path, {
      headers: token ? { Authorization: `Bearer ${token}` } : undefined,
    });
  },
});

export {
  notificationPreferencesApi,
  type NotificationType,
  type NotificationPreference,
} from "./notificationPreferences";
