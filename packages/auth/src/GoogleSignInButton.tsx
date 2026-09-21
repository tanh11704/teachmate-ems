import { useEffect, useRef } from "react";
import { useAuthSession } from "./AuthProvider";

declare global {
  interface Window {
    google?: {
      accounts: {
        id: {
          initialize: (options: object) => void;
          renderButton: (element: HTMLElement, options: object) => void;
        };
      };
    };
  }
}

export function GoogleSignInButton({
  onSuccess,
  onError,
}: {
  onSuccess: () => void;
  onError: (message: string) => void;
}) {
  const auth = useAuthSession();
  const container = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!auth?.googleClientId || !container.current) return;
    const render = () => {
      if (!window.google || !container.current) return;
      window.google.accounts.id.initialize({
        client_id: auth.googleClientId,
        callback: async ({ credential }: { credential: string }) => {
          try {
            await auth.authenticateWithGoogle(credential);
            onSuccess();
          } catch (error) {
            onError(error instanceof Error ? error.message : "Không thể đăng nhập bằng Google.");
          }
        },
      });
      window.google.accounts.id.renderButton(container.current, {
        theme: "outline",
        size: "large",
        width: 320,
        text: "continue_with",
      });
    };
    const script = document.querySelector<HTMLScriptElement>("script[data-google-identity]");
    if (script) {
      if (window.google) render();
      else script.addEventListener("load", render, { once: true });
      return;
    }
    const next = document.createElement("script");
    next.src = "https://accounts.google.com/gsi/client";
    next.async = true;
    next.dataset.googleIdentity = "true";
    next.onload = render;
    document.head.appendChild(next);
  }, [auth, onError, onSuccess]);

  return auth?.googleClientId ? <div className="flex justify-center" ref={container} /> : null;
}
