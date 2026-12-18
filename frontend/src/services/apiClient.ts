import axios, { AxiosError } from 'axios';
import { useAuthStore } from '@/store/useAuthStore';
import type { ApiResponse } from '@/types/models';

export function getApiBaseRoot(): string {
  return (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api/v1').replace(
    /\/$/,
    ''
  );
}

export function resolveUploadUrl(rawUrl: string): string {
  if (rawUrl && rawUrl.startsWith('/uploads/')) {
    const apiOrigin = getApiBaseRoot().replace(/\/api\/v1\/?$/, '');
    return `${apiOrigin}${rawUrl}`;
  }
  return rawUrl;
}

export function unwrapApiData<T>(payload: ApiResponse<T> | T): T {
  if (
    payload &&
    typeof payload === 'object' &&
    'data' in payload &&
    'status' in payload
  ) {
    return (payload as ApiResponse<T>).data;
  }
  return payload as T;
}

export const apiClient = axios.create({
  baseURL: getApiBaseRoot(),
  timeout: 15000,
  headers: {
    'Content-Type': 'application/json',
  },
});

apiClient.interceptors.request.use((config) => {
  const token =
    useAuthStore.getState().accessToken || localStorage.getItem('auth_token');
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

apiClient.interceptors.response.use(
  (response) => response,
  (error: AxiosError<{ message?: string; status?: number }>) => {
    // Nếu token đã hết hạn hoặc bị thu hồi trên máy chủ (token_version tăng khi khóa TK / đăng xuất)
    if (error.response?.status === 401) {
      const isAuthEndpoint =
        error.config?.url?.includes('/auth/verify-otp') ||
        error.config?.url?.includes('/auth/google') ||
        error.config?.url?.includes('/auth/send-otp');

      if (!isAuthEndpoint && localStorage.getItem('auth_token')) {
        useAuthStore.getState().clearAuth();
      }
    }
    return Promise.reject(error);
  }
);

/**
 * Trích xuất thông báo lỗi chuẩn hóa từ phản hồi GlobalExceptionHandler (CN 04)
 */
export function getApiErrorMessage(
  error: unknown,
  fallbackMessage = 'Đã có lỗi xảy ra. Vui lòng thử lại.'
): string {
  if (axios.isAxiosError(error)) {
    const data = error.response?.data as
      | { message?: string; fieldErrors?: Record<string, string> }
      | undefined;
    if (data?.fieldErrors && Object.keys(data.fieldErrors).length > 0) {
      const details = Object.values(data.fieldErrors).join(' • ');
      if (data.message && !details.includes(data.message)) {
        return `${data.message}: ${details}`;
      }
      return details;
    }
    if (data?.message) {
      return data.message;
    }
    if (error.message === 'Network Error') {
      return 'Không thể kết nối đến máy chủ. Vui lòng kiểm tra kết nối mạng và thử lại.';
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return fallbackMessage;
}
