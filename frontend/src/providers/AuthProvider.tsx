import React, { createContext, useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { Loader2 } from 'lucide-react';
import axios from 'axios';
import api from '@/lib/api';
import { setAccessToken, endSession, NotAnOfficialError } from '@/lib/auth';
import type { OfficialRole } from '@/lib/adminApi';

export interface AuthUser {
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  roles: OfficialRole[];
}

export interface AuthContextValue {
  user: AuthUser | null;
  login: (email: string, password: string, redirectTo?: string) => Promise<void>;
  logout: () => void;
  isLoading: boolean;
  /** Used by AdminBootstrapGate to store JWT after bootstrap without navigating */
  setAuthFromToken: (token: string, authUser: AuthUser) => void;
}

interface AuthResponse {
  accessToken: string;
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  roles: AuthUser['roles'];
}

const OFFICIAL_ROLES: OfficialRole[] = ['ADMIN', 'RACE_DIRECTOR', 'REFEREE', 'SCRUTINEER'];

function isOfficial(roles: AuthUser['roles']): boolean {
  return roles.some((r) => OFFICIAL_ROLES.includes(r));
}

function authResponseToUser(data: AuthResponse): AuthUser {
  return { id: data.id, email: data.email, firstName: data.firstName, lastName: data.lastName, roles: data.roles };
}

// eslint-disable-next-line react-refresh/only-export-components
export const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const navigate = useNavigate();

  useEffect(() => {
    // Attempt silent session restore via HttpOnly refresh cookie
    axios
      .post<AuthResponse>('/api/v1/auth/refresh', {}, { withCredentials: true })
      .then(({ data }) => {
        // A refresh cookie from an account with no official role does not restore a session
        if (!isOfficial(data.roles)) return;
        setAccessToken(data.accessToken);
        setUser(authResponseToUser(data));
      })
      .catch(() => {
        // No valid refresh cookie — user remains unauthenticated
      })
      .finally(() => {
        setIsLoading(false);
      });
  }, []);

  const login = async (email: string, password: string, redirectTo?: string): Promise<void> => {
    const { data } = await api.post<AuthResponse>('/api/v1/auth/login', { email, password });
    const authUser = authResponseToUser(data);
    if (!isOfficial(authUser.roles)) {
      throw new NotAnOfficialError();
    }
    setAccessToken(data.accessToken);
    setUser(authUser);

    // A scrutineer with no other role has only their own screen
    const scrutineerOnly = authUser.roles.length > 0 && authUser.roles.every((r) => r === 'SCRUTINEER');
    navigate(redirectTo ?? (scrutineerOnly ? '/scrutineering' : '/admin'));
  };

  const logout = () => {
    // The token is dropped at once. Then, once any refresh already under way has finished, this browser's
    // refresh token is revoked on the server, or the cookie would sign the official straight back in on the
    // next load. Best effort: signing out here must work even when the server cannot be reached.
    void endSession()
      .then(() => api.delete('/api/v1/auth/refresh'))
      .catch(() => {});
    setUser(null);
    navigate('/login');
  };

  const setAuthFromToken = (token: string, authUser: AuthUser) => {
    setAccessToken(token);
    setUser(authUser);
  };

  if (isLoading) {
    return (
      <div className="flex min-h-screen items-center justify-center">
        <Loader2 className="h-8 w-8 animate-spin text-primary" />
      </div>
    );
  }

  return (
    <AuthContext.Provider
      value={{ user, login, logout, isLoading, setAuthFromToken }}
    >
      {children}
    </AuthContext.Provider>
  );
}
