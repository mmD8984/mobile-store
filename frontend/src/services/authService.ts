import { apiClient } from './apiClient';
import { ApiResponse, AuthResponse, User } from '@/types/models';

export const TURNSTILE_INVISIBLE_TEST_SITE_KEY = '1x00000000000000000000BB';

const KNOWN_TURNSTILE_TEST_SITE_KEYS = new Set<string>([
  '1x00000000000000000000BB', // Invisible - Always passes
  '2x00000000000000000000BB', // Invisible - Always blocks
  '1x00000000000000000000AA', // Visible - Always passes (legacy)
  '2x00000000000000000000AB', // Visible - Always blocks (legacy)
  '3x00000000000000000000FF', // Visible - Interactive challenge
]);

export function isTurnstileTestSiteKey(siteKey?: string | null): boolean {
  if (!siteKey) return false;
  return KNOWN_TURNSTILE_TEST_SITE_KEYS.has(siteKey.trim());
}

export interface TurnstileConfigDto {
  enabled: boolean;
  siteKey: string;
  usingTestKey: boolean;
  widgetMode?: 'invisible';
  configError?: string;
}

export function getOrCreateDeviceFingerprint(): string {
  if (typeof window === 'undefined') return 'server';
  const key = 'ms_device_fp';
  let fp = localStorage.getItem(key);
  if (!fp) {
    fp = 'fp_' + Date.now().toString(36) + '_' + Math.random().toString(36).slice(2, 10);
    localStorage.setItem(key, fp);
  }
  return fp;
}

export const authService = {
  async getTurnstileConfig(): Promise<TurnstileConfigDto> {
    const envSiteKey = (import.meta.env.VITE_TURNSTILE_SITE_KEY || '').trim();
    const isProd = Boolean(import.meta.env.PROD);

    try {
      const response = await apiClient.get<ApiResponse<TurnstileConfigDto>>('/auth/turnstile-config');
      const remote = response.data.data;

      if (!remote.enabled) {
        return {
          enabled: false,
          siteKey: '',
          usingTestKey: false,
          widgetMode: 'invisible',
        };
      }

      const remoteKey = (remote.siteKey || '').trim();

      if (isProd) {
        const prodKey = envSiteKey || remoteKey;
        if (!prodKey || isTurnstileTestSiteKey(prodKey)) {
          return {
            enabled: true,
            siteKey: '',
            usingTestKey: false,
            widgetMode: 'invisible',
            configError:
              'Hệ thống chưa cấu hình khóa bảo mật Cloudflare Turnstile Invisible cho môi trường Production.',
          };
        }
        return {
          enabled: true,
          siteKey: prodKey,
          usingTestKey: false,
          widgetMode: 'invisible',
        };
      }

      // Môi trường Development:
      // - Nếu Backend đã cấu hình khóa thật (không phải khóa test), ưu tiên khóa thật đó (trừ khi dev chủ động ghi đè qua envSiteKey khác).
      // - Nếu đang dùng khóa thử nghiệm (bao gồm khóa Visible cũ 1x...AA khi chưa khởi động lại Backend), chuyển sang khóa thử nghiệm Invisible (1x...BB hoặc envSiteKey).
      let resolvedDevKey = remoteKey;
      if (!remoteKey || isTurnstileTestSiteKey(remoteKey)) {
        resolvedDevKey = envSiteKey || TURNSTILE_INVISIBLE_TEST_SITE_KEY;
      } else if (envSiteKey && !isTurnstileTestSiteKey(envSiteKey)) {
        resolvedDevKey = envSiteKey;
      }

      if (resolvedDevKey === '1x00000000000000000000AA') {
        resolvedDevKey = TURNSTILE_INVISIBLE_TEST_SITE_KEY;
      }

      return {
        enabled: true,
        siteKey: resolvedDevKey,
        usingTestKey: isTurnstileTestSiteKey(resolvedDevKey),
        widgetMode: 'invisible',
      };
    } catch {
      if (isProd) {
        if (envSiteKey && !isTurnstileTestSiteKey(envSiteKey)) {
          return {
            enabled: true,
            siteKey: envSiteKey,
            usingTestKey: false,
            widgetMode: 'invisible',
          };
        }
        return {
          enabled: false,
          siteKey: '',
          usingTestKey: false,
          widgetMode: 'invisible',
        };
      }

      const fallbackDevKey =
        envSiteKey && envSiteKey !== '1x00000000000000000000AA'
          ? envSiteKey
          : TURNSTILE_INVISIBLE_TEST_SITE_KEY;

      return {
        enabled: false,
        siteKey: fallbackDevKey,
        usingTestKey: isTurnstileTestSiteKey(fallbackDevKey),
        widgetMode: 'invisible',
      };
    }
  },

  async sendOtp(phoneNumber: string, turnstileToken?: string): Promise<ApiResponse<void>> {
    const response = await apiClient.post<ApiResponse<void>>('/auth/send-otp', {
      phoneNumber: phoneNumber.trim(),
      turnstileToken: turnstileToken || undefined,
      deviceFingerprint: getOrCreateDeviceFingerprint(),
    });
    return response.data;
  },

  async verifyOtp(phoneNumber: string, otpCode: string): Promise<ApiResponse<AuthResponse>> {
    const response = await apiClient.post<ApiResponse<AuthResponse>>('/auth/verify-otp', {
      phoneNumber: phoneNumber.trim(),
      otpCode: otpCode.trim(),
    });
    return response.data;
  },

  async loginWithGoogle(idToken: string): Promise<ApiResponse<AuthResponse>> {
    const response = await apiClient.post<ApiResponse<AuthResponse>>('/auth/google', {
      idToken: idToken.trim(),
    });
    return response.data;
  },

  async getCurrentUser(): Promise<ApiResponse<User>> {
    const response = await apiClient.get<ApiResponse<User>>('/auth/me');
    return response.data;
  },

  async logout(): Promise<ApiResponse<void>> {
    const response = await apiClient.post<ApiResponse<void>>('/auth/logout');
    return response.data;
  },
};
