const key = "teachmate.notification-return-path";
const allowed = /^\/notifications\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
// Only an internal resource path, never a credential. The destination still enforces ownership.
export function rememberNotificationPath(path: string) {
  if (allowed.test(path)) window.sessionStorage.setItem(key, path);
  else clearNotificationPath();
}
export function notificationReturnPath() {
  const path = window.sessionStorage.getItem(key);
  return path && allowed.test(path) ? path : null;
}
export function clearNotificationPath() {
  window.sessionStorage.removeItem(key);
}
