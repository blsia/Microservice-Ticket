import React, { createContext, useContext, useEffect, useState } from "react";

const TOKEN_KEY = "etp_access_token";

export interface AuthUser {
  access_token: string;
  profile: {
    sub?: string;
    name?: string;
    email?: string;
    preferred_username?: string;
  };
}

interface AuthContextValue {
  isLoading: boolean;
  isAuthenticated: boolean;
  user: AuthUser | null;
  signinRedirect: () => void;
  signoutRedirect: () => void;
  login: (email: string, password: string) => Promise<void>;
  register: (name: string, email: string, password: string, role?: string) => Promise<string>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

function decodeJwtPayload(token: string): Record<string, unknown> {
  try {
    const part = token.split(".")[1];
    const base64 = part.replace(/-/g, "+").replace(/_/g, "/");
    return JSON.parse(atob(base64));
  } catch {
    return {};
  }
}

function buildUser(token: string): AuthUser | null {
  const payload = decodeJwtPayload(token);
  const exp = typeof payload.exp === "number" ? payload.exp : 0;
  if (exp && exp * 1000 < Date.now()) {
    localStorage.removeItem(TOKEN_KEY);
    return null;
  }
  return {
    access_token: token,
    profile: {
      sub: payload.sub as string | undefined,
      email: payload.email as string | undefined,
      preferred_username: payload.preferred_username as string | undefined,
      name: (payload.preferred_username as string | undefined) || (payload.email as string | undefined),
    },
  };
}

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [isLoading, setIsLoading] = useState(true);

  useEffect(() => {
    const saved = localStorage.getItem(TOKEN_KEY);
    if (saved) {
      setUser(buildUser(saved));
    }
    setIsLoading(false);
  }, []);

  const login = async (email: string, password: string) => {
    const res = await fetch("/api/v1/auth/login", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email, password }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(data.message || "Login failed");
    }
    localStorage.setItem(TOKEN_KEY, data.accessToken);
    setUser(buildUser(data.accessToken));
  };

  const register = async (name: string, email: string, password: string, role = "USER") => {
    const res = await fetch("/api/v1/auth/register", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name, email, password, role }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(data.message || "Registration failed");
    }
    return data.message || "Registration successful. Please verify your email.";
  };

  const signinRedirect = () => {
    window.location.href = "/login";
  };

  const signoutRedirect = () => {
    localStorage.removeItem(TOKEN_KEY);
    setUser(null);
    window.location.href = "/";
  };

  return (
    <AuthContext.Provider
      value={{
        isLoading,
        isAuthenticated: !!user,
        user,
        signinRedirect,
        signoutRedirect,
        login,
        register,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
};

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error("useAuth must be used inside AuthProvider");
  }
  return ctx;
}
