export const pendingJoinCodeKey = "examtwin.pending-classroom-code";
export function extractJoinCode(value: string): string {
  const text = value.trim();
  try {
    return (new URL(text).searchParams.get("code") ?? text).trim().toUpperCase();
  } catch {
    return text.toUpperCase();
  }
}
export function initialJoinCode() {
  const urlCode = new URLSearchParams(window.location.search).get("code");
  return extractJoinCode(urlCode ?? window.sessionStorage.getItem(pendingJoinCodeKey) ?? "");
}
