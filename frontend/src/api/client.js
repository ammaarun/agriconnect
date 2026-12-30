import axios from 'axios';

export const TOKEN_STORAGE_KEY = 'agriconnect_access_token';
export const USER_STORAGE_KEY = 'agriconnect_user';
export const DEFAULT_REQUEST_TIMEOUT_MS = 20000;

const DEFAULT_API_BASE =
  (import.meta.env ? import.meta.env.VITE_API_BASE_URL : undefined) || '/api';

function decodeBase64Url(segment) {
  const padded = segment.replace(/-/g, '+').replace(/_/g, '/')
    .padEnd(Math.ceil(segment.length / 4) * 4, '=');
  if (typeof globalThis.atob === 'function') {
    return globalThis.atob(padded);
  }
  if (typeof globalThis.Buffer === 'function') {
    return globalThis.Buffer.from(padded, 'base64').toString('utf8');
  }
  return null;
}

export function isJwtExpired(token, nowSeconds = Math.floor(Date.now() / 1000)) {
  if (typeof token !== 'string' || !token.trim()) {
    return false;
  }
  const parts = token.trim().split('.');
  if (parts.length !== 3) {
    return false;
  }
  try {
    const decoded = decodeBase64Url(parts[1]);
    if (!decoded) return true;
    const payload = JSON.parse(decoded);
    if (typeof payload?.exp !== 'number') {
      return false;
    }
    return payload.exp <= nowSeconds;
  } catch {
    return true;
  }
}

export function resolveValidAuthToken(
  storage = typeof localStorage !== 'undefined' ? localStorage : null,
  onExpired = null,
  nowSeconds = Math.floor(Date.now() / 1000)
) {
  if (!storage) return null;
  const token = storage.getItem(TOKEN_STORAGE_KEY);
  if (!token) return null;

  if (isJwtExpired(token, nowSeconds)) {
    storage.removeItem(TOKEN_STORAGE_KEY);
    storage.removeItem(USER_STORAGE_KEY);
    if (typeof onExpired === 'function') {
      onExpired();
    } else if (typeof window !== 'undefined') {
      window.dispatchEvent(new Event('agriconnect:unauthorized'));
    }
    return null;
  }
  return token;
}

const apiClient = axios.create({
  baseURL: DEFAULT_API_BASE,
  timeout: DEFAULT_REQUEST_TIMEOUT_MS,
  headers: {
    'Content-Type': 'application/json',
  },
});

apiClient.interceptors.request.use((config) => {
  const token = resolveValidAuthToken();
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  } else if (config.headers?.Authorization) {
    delete config.headers.Authorization;
  }
  return config;
});

apiClient.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status === 401) {
      const hasToken = Boolean(localStorage.getItem(TOKEN_STORAGE_KEY));
      if (hasToken) {
        localStorage.removeItem(TOKEN_STORAGE_KEY);
        localStorage.removeItem(USER_STORAGE_KEY);
        if (typeof window !== 'undefined') {
          window.dispatchEvent(new Event('agriconnect:unauthorized'));
        }
      }
    }
    return Promise.reject(error);
  }
);

export function extractApiError(error, fallback = 'Something went wrong. Please try again.') {
  if (
    error?.code === 'ECONNABORTED' ||
    (typeof error?.message === 'string' && error.message.toLowerCase().includes('timeout'))
  ) {
    return {
      message: 'The request timed out. Please try again in a moment.',
      fieldErrors: {},
    };
  }
  const data = error?.response?.data;
  if (data && typeof data === 'object') {
    if (data.fieldErrors && typeof data.fieldErrors === 'object') {
      const firstFieldMsg = Object.values(data.fieldErrors)[0];
      return {
        message: data.message || firstFieldMsg || fallback,
        fieldErrors: data.fieldErrors,
      };
    }
    if (data.message) {
      return { message: data.message, fieldErrors: {} };
    }
  }
  return { message: error?.message || fallback, fieldErrors: {} };
}

export function resolveImageUrl(imageUrl, apiBase = DEFAULT_API_BASE) {
  if (!imageUrl) return '';
  if (imageUrl.startsWith('http://') || imageUrl.startsWith('https://')) {
    return imageUrl;
  }
  const normalized = imageUrl.startsWith('/') ? imageUrl : `/${imageUrl}`;
  if (apiBase.startsWith('http://') || apiBase.startsWith('https://')) {
    const origin = apiBase.replace(/\/api\/?$/, '');
    return `${origin}${normalized}`;
  }
  return normalized;
}

export function formatCurrency(amount) {
  const value = Number(amount ?? 0);
  return new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency: 'INR',
    maximumFractionDigits: 2,
  }).format(Number.isNaN(value) ? 0 : value);
}

export function formatDateTime(isoString) {
  if (!isoString) return '—';
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) return isoString;
  return date.toLocaleString('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  });
}

export default apiClient;
