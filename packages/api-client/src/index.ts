export type ApiClientOptions = {
  baseUrl: string;
  getAccessToken?: () => string | undefined;
};

export const createApiClient = ({ baseUrl, getAccessToken }: ApiClientOptions) => ({
  async get<T>(path: string): Promise<T> {
    const token = getAccessToken?.();
    const response = await fetch(`${baseUrl}${path}`, {
      headers: token ? { Authorization: `Bearer ${token}` } : undefined,
    });

    if (!response.ok) {
      throw new Error(`API request failed with status ${response.status}`);
    }

    return response.json() as Promise<T>;
  },
});
