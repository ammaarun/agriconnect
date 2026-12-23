import axios from 'axios';

export const TOKEN_STORAGE_KEY = 'agriconnect_access_token';
export const USER_STORAGE_KEY = 'agriconnect_user';

const DEFAULT_API_BASE =
  (import.meta.env ? import.meta.env.VITE_API_BASE_URL : undefined) || '/api';

const apiClient = axios.create({
  baseURL: DEFAULT_API_BASE,
  headers: {
    'Content-Type': 'application/json',
  },
});

apiClient.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_STORAGE_KEY);
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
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
        window.dispatchEvent(new Event('agriconnect:unauthorized'));
      }
    }
    return Promise.reject(error);
  }
);

export function extractApiError(error, fallback = 'Something went wrong. Please try again.') {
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
