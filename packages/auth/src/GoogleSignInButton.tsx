import { useEffect, useRef } from "react";
import { useAuthSession } from "./AuthContext";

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
    let lastWidth = 0;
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
      const width = Math.min(400, Math.floor(container.current.getBoundingClientRect().width));
      if (width <= 0 || width === lastWidth) return;
      lastWidth = width;
      container.current.replaceChildren();
      window.google.accounts.id.renderButton(container.current, {
        theme: "outline",
        size: "large",
        width,
        shape: "rectangular",
        locale: "vi",
        text: "continue_with",
      });
    };
    const observer = new ResizeObserver(render);
    observer.observe(container.current);
    let script = document.querySelector<HTMLScriptElement>("script[data-google-identity]");
    if (!script) {
      script = document.createElement("script");
      script.src = "https://accounts.google.com/gsi/client";
      script.async = true;
      script.dataset.googleIdentity = "true";
      document.head.appendChild(script);
    }
    script.addEventListener("load", render);
    render();
    return () => {
      observer.disconnect();
      script.removeEventListener("load", render);
    };
  }, [auth, onError, onSuccess]);

  return auth?.googleClientId ? (
    <div className="flex min-h-11 w-full justify-center" ref={container} />
  ) : null;
}
