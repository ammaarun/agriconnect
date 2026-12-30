import { createContext, useCallback, useContext, useEffect, useState } from 'react';
import apiClient, {
  isJwtExpired,
  TOKEN_STORAGE_KEY,
  USER_STORAGE_KEY,
} from '../api/client';

const AuthContext = createContext(null);

function readStoredUser() {
  try {
    const raw = localStorage.getItem(USER_STORAGE_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export function AuthProvider({ children }) {
  const [user, setUser] = useState(readStoredUser);
  const [loading, setLoading] = useState(Boolean(localStorage.getItem(TOKEN_STORAGE_KEY)));

  const clearAuth = useCallback(() => {
    localStorage.removeItem(TOKEN_STORAGE_KEY);
    localStorage.removeItem(USER_STORAGE_KEY);
    setUser(null);
  }, []);

  const verifySession = useCallback(async () => {
    const token = localStorage.getItem(TOKEN_STORAGE_KEY);
    if (!token || isJwtExpired(token)) {
      if (token) {
        clearAuth();
      }
      setLoading(false);
      return;
    }
    try {
      const { data } = await apiClient.get('/me');
      setUser((prev) => {
        const merged = {
          userId: data.userId,
          email: data.email,
          role: data.role,
          fullName: prev?.fullName || data.email,
        };
        localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(merged));
        return merged;
      });
    } catch {
      clearAuth();
    } finally {
      setLoading(false);
    }
  }, [clearAuth]);

  useEffect(() => {
    verifySession();
    const onUnauthorized = () => clearAuth();
    window.addEventListener('agriconnect:unauthorized', onUnauthorized);
    return () => window.removeEventListener('agriconnect:unauthorized', onUnauthorized);
  }, [verifySession, clearAuth]);

  const login = async (email, password) => {
    const { data } = await apiClient.post('/auth/login', { email, password });
    const sessionUser = {
      userId: data.userId,
      email: data.email,
      fullName: data.fullName,
      role: data.role,
    };
    localStorage.setItem(TOKEN_STORAGE_KEY, data.accessToken);
    localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(sessionUser));
    setUser(sessionUser);
    return sessionUser;
  };

  const registerConsumer = async (payload) => {
    const { data } = await apiClient.post('/auth/register/consumer', payload);
    return data;
  };

  const registerFarmer = async (payload) => {
    const { data } = await apiClient.post('/auth/register/farmer', payload);
    return data;
  };

  const logout = () => {
    clearAuth();
  };

  return (
    <AuthContext.Provider
      value={{
        user,
        loading,
        isAuthenticated: Boolean(user),
        login,
        registerConsumer,
        registerFarmer,
        logout,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}
