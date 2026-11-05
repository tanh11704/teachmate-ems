export function callbackDestination(path: string, origin: string): string {
  try {
    const target = new URL(path, origin);
    return target.origin === new URL(origin).origin
      ? `${target.pathname}${target.search}${target.hash}`
      : "/";
  } catch {
    return "/";
  }
}
