import React, { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
import {
  AlertCircle,
  ArrowLeft,
  ArrowRight,
  CheckCircle2,
  Loader2,
  Mail,
  Moon,
  Phone,
  RefreshCw,
  Smartphone,
  Sun,
} from 'lucide-react';
import { useAuthStore } from '@/store/useAuthStore';
import { useUiStore } from '@/store/useUiStore';
import {
  authService,
  TURNSTILE_INVISIBLE_TEST_SITE_KEY,
  TurnstileConfigDto,
} from '@/services/authService';
import { getApiErrorMessage } from '@/services/apiClient';
import { resolvePostLoginRedirect } from '@/utils/navigation';
import { ToastViewport } from '@/components/ui/ToastViewport';
import { LoginShowcasePanel } from '@/components/auth/LoginShowcasePanel';

interface GoogleCredentialResponse {
  credential?: string;
  select_by?: string;
}

interface GoogleIdConfiguration {
  client_id: string;
  callback: (response: GoogleCredentialResponse) => void;
  auto_select?: boolean;
  cancel_on_tap_outside?: boolean;
  ux_mode?: 'popup' | 'redirect';
  context?: 'signin' | 'signup' | 'use';
}

interface GoogleGsiButtonConfiguration {
  type?: 'standard' | 'icon';
  theme?: 'outline' | 'filled_blue' | 'filled_black';
  size?: 'large' | 'medium' | 'small';
  text?: 'signin_with' | 'signup_with' | 'continue_with' | 'signin';
  shape?: 'rectangular' | 'pill' | 'circle' | 'square';
  logo_alignment?: 'left' | 'center';
  width?: number;
  locale?: string;
}

interface TurnstileRenderOptions {
  sitekey: string;
  theme?: 'light' | 'dark' | 'auto';
  appearance?: 'always' | 'execute' | 'interaction-only';
  execution?: 'render' | 'execute';
  retry?: 'auto' | 'never';
  'retry-interval'?: number;
  'refresh-expired'?: 'auto' | 'manual' | 'never';
  'refresh-timeout'?: 'auto' | 'manual' | 'never';
  callback?: (token: string) => void;
  'expired-callback'?: () => void;
  'timeout-callback'?: () => void;
  'error-callback'?: (errorCode?: string) => boolean | void;
}

declare global {
  interface Window {
    google?: {
      accounts?: {
        id?: {
          initialize: (config: GoogleIdConfiguration) => void;
          renderButton: (
            parent: HTMLElement,
            options: GoogleGsiButtonConfiguration
          ) => void;
          prompt: () => void;
          cancel: () => void;
        };
      };
    };
    turnstile?: {
      render: (container: HTMLElement, options: TurnstileRenderOptions) => string;
      execute?: (
        container?: HTMLElement | string,
        options?: TurnstileRenderOptions
      ) => void;
      reset: (widgetId?: string) => void;
      remove: (widgetId?: string) => void;
      isExpired?: (widgetId?: string) => boolean;
    };
  }
}

const GOOGLE_GSI_SCRIPT_ID = 'google-gsi-client-script';
const GOOGLE_GSI_SCRIPT_SRC = 'https://accounts.google.com/gsi/client';
const TURNSTILE_SCRIPT_ID = 'cf-turnstile-script';
const TURNSTILE_SCRIPT_SRC =
  'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
const TURNSTILE_TOKEN_MAX_AGE_MS = 240_000;
const TURNSTILE_VERIFY_TIMEOUT_MS = 10_000;

let googleGsiLoadPromise: Promise<void> | null = null;
let turnstileLoadPromise: Promise<void> | null = null;

export function loadGoogleGsiScriptOnce(): Promise<void> {
  if (typeof window === 'undefined') {
    return Promise.reject(new Error('Trình duyệt không khả dụng.'));
  }
  if (window.google?.accounts?.id) {
    return Promise.resolve();
  }
  if (googleGsiLoadPromise) {
    return googleGsiLoadPromise;
  }

  googleGsiLoadPromise = new Promise<void>((resolve, reject) => {
    const existingScript =
      (document.getElementById(GOOGLE_GSI_SCRIPT_ID) as HTMLScriptElement | null) ||
      (document.querySelector(
        `script[src="${GOOGLE_GSI_SCRIPT_SRC}"]`
      ) as HTMLScriptElement | null);

    if (existingScript) {
      if (window.google?.accounts?.id) {
        resolve();
        return;
      }
      existingScript.addEventListener('load', () => resolve(), { once: true });
      existingScript.addEventListener(
        'error',
        () => {
          googleGsiLoadPromise = null;
          reject(new Error('Không thể tải dịch vụ đăng nhập Google.'));
        },
        { once: true }
      );
      return;
    }

    const script = document.createElement('script');
    script.id = GOOGLE_GSI_SCRIPT_ID;
    script.src = GOOGLE_GSI_SCRIPT_SRC;
    script.async = true;
    script.defer = true;
    script.onload = () => resolve();
    script.onerror = () => {
      googleGsiLoadPromise = null;
      script.remove();
      reject(
        new Error('Không thể kết nối dịch vụ đăng nhập Google. Vui lòng kiểm tra mạng.')
      );
    };
    document.head.appendChild(script);
  });

  return googleGsiLoadPromise;
}

export function loadTurnstileScriptOnce(): Promise<void> {
  if (typeof window === 'undefined') {
    return Promise.reject(new Error('Trình duyệt không khả dụng.'));
  }
  if (window.turnstile) {
    return Promise.resolve();
  }
  if (turnstileLoadPromise) {
    return turnstileLoadPromise;
  }

  turnstileLoadPromise = new Promise<void>((resolve, reject) => {
    const existing = document.getElementById(
      TURNSTILE_SCRIPT_ID
    ) as HTMLScriptElement | null;
    if (existing) {
      if (window.turnstile) {
        resolve();
        return;
      }
      existing.addEventListener('load', () => resolve(), { once: true });
      existing.addEventListener(
        'error',
        () => {
          turnstileLoadPromise = null;
          existing.remove();
          reject(new Error('Không thể tải tiện ích xác minh bảo mật.'));
        },
        { once: true }
      );
      return;
    }

    const script = document.createElement('script');
    script.id = TURNSTILE_SCRIPT_ID;
    script.src = TURNSTILE_SCRIPT_SRC;
    script.async = true;
    script.defer = true;
    script.onload = () => resolve();
    script.onerror = () => {
      turnstileLoadPromise = null;
      script.remove();
      reject(new Error('Không thể tải tiện ích xác minh bảo mật.'));
    };
    document.head.appendChild(script);
  });

  return turnstileLoadPromise;
}

export function isGoogleClientIdValid(clientId?: string | null): boolean {
  if (!clientId) return false;
  const trimmed = clientId.trim();
  return (
    trimmed.length > 0 &&
    !trimmed.startsWith('YOUR_GOOGLE_CLIENT_ID') &&
    !trimmed.startsWith('<')
  );
}

type LoginTab = 'phone' | 'google';

export const LoginPage: React.FC = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { setAuth } = useAuthStore();
  const { theme, toggleTheme, showToast } = useUiStore();

  const [activeTab, setActiveTab] = useState<LoginTab>('phone');
  const [phoneStep, setPhoneStep] = useState<'enter-phone' | 'enter-otp'>(
    'enter-phone'
  );
  const [phoneNumber, setPhoneNumber] = useState('');
  const [otpDigits, setOtpDigits] = useState<string[]>(['', '', '', '', '', '']);
  const [countdown, setCountdown] = useState(0);
  const [isVerifyingTurnstile, setIsVerifyingTurnstile] = useState(false);
  const [isSendingOtp, setIsSendingOtp] = useState(false);
  const [isVerifyingAuth, setIsVerifyingAuth] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successNotice, setSuccessNotice] = useState<string | null>(null);

  const [turnstileConfig, setTurnstileConfig] = useState<TurnstileConfigDto>({
    enabled: false,
    siteKey: '',
    usingTestKey: false,
    widgetMode: 'invisible',
  });
  const turnstileContainerRef = useRef<HTMLDivElement | null>(null);
  const turnstileWidgetIdRef = useRef<string | null>(null);
  const turnstileTokenRef = useRef<{ token: string; issuedAt: number } | null>(
    null
  );
  const turnstileInFlightRef = useRef<boolean>(false);
  const turnstilePendingRef = useRef<{
    resolve: (token: string) => void;
    reject: (error: Error) => void;
    timerId: number;
  } | null>(null);
  const themeRef = useRef(theme);
  themeRef.current = theme;

  const isBusy = isVerifyingTurnstile || isSendingOtp || isVerifyingAuth;

  const rawGoogleClientId = (
    import.meta.env.VITE_GOOGLE_OAUTH_CLIENT_ID || ''
  ).trim();
  const isGoogleConfigured = isGoogleClientIdValid(rawGoogleClientId);
  const googleButtonContainerRef = useRef<HTMLDivElement | null>(null);
  const [gsiLoadError, setGsiLoadError] = useState<string | null>(null);

  const otpInputRefs = useRef<(HTMLInputElement | null)[]>([]);

  const settlePendingTurnstile = (
    outcome: { token: string } | { error: Error }
  ) => {
    const pending = turnstilePendingRef.current;
    if (!pending) return false;
    turnstilePendingRef.current = null;
    window.clearTimeout(pending.timerId);
    if ('token' in outcome) {
      pending.resolve(outcome.token);
    } else {
      pending.reject(outcome.error);
    }
    return true;
  };

  const mountInvisibleTurnstileWidget = (): boolean => {
    const container = turnstileContainerRef.current;
    if (!window.turnstile || !container || !turnstileConfig.siteKey) {
      return false;
    }

    if (turnstileWidgetIdRef.current) {
      try {
        window.turnstile.remove(turnstileWidgetIdRef.current);
      } catch {
        // ignore cleanup error
      }
      turnstileWidgetIdRef.current = null;
    }

    container.innerHTML = '';
    turnstileTokenRef.current = null;
    turnstileInFlightRef.current = true;

    const widgetId = window.turnstile.render(container, {
      sitekey: turnstileConfig.siteKey,
      theme: themeRef.current === 'dark' ? 'dark' : 'light',
      appearance: 'interaction-only',
      execution: 'render',
      retry: 'auto',
      'retry-interval': 2000,
      'refresh-expired': 'auto',
      'refresh-timeout': 'auto',
      callback: (token: string) => {
        turnstileInFlightRef.current = false;
        // Nếu người dùng đang chờ gửi OTP, tiêu thụ ngay token vừa cấp; ngược lại lưu sẵn cho lần bấm tới
        const consumedImmediately = settlePendingTurnstile({ token });
        if (!consumedImmediately) {
          turnstileTokenRef.current = { token, issuedAt: Date.now() };
        }
      },
      'expired-callback': () => {
        turnstileTokenRef.current = null;
        if (turnstileWidgetIdRef.current && window.turnstile) {
          try {
            turnstileInFlightRef.current = true;
            window.turnstile.reset(turnstileWidgetIdRef.current);
          } catch {
            turnstileInFlightRef.current = false;
          }
        }
      },
      'timeout-callback': () => {
        turnstileTokenRef.current = null;
        turnstileInFlightRef.current = false;
        settlePendingTurnstile({
          error: new Error(
            'Phiên xác minh bảo mật đã hết thời gian chờ. Vui lòng bấm thử lại.'
          ),
        });
      },
      'error-callback': () => {
        turnstileTokenRef.current = null;
        turnstileInFlightRef.current = false;
        settlePendingTurnstile({
          error: new Error(
            'Không thể hoàn tất xác minh bảo mật tự động. Vui lòng bấm thử lại.'
          ),
        });
        return true;
      },
    });

    turnstileWidgetIdRef.current = widgetId;
    return true;
  };

  const refreshTurnstileInBackground = () => {
    turnstileTokenRef.current = null;
    if (
      !turnstileConfig.enabled ||
      !turnstileConfig.siteKey ||
      !turnstileWidgetIdRef.current ||
      !window.turnstile
    ) {
      return;
    }
    try {
      turnstileInFlightRef.current = true;
      window.turnstile.reset(turnstileWidgetIdRef.current);
    } catch {
      turnstileInFlightRef.current = false;
    }
  };

  const acquireTurnstileToken = async (): Promise<string> => {
    if (!turnstileConfig.enabled) {
      return '';
    }
    if (turnstileConfig.configError || !turnstileConfig.siteKey) {
      throw new Error(
        turnstileConfig.configError ||
          'Chưa cấu hình khóa xác minh bảo mật Cloudflare Turnstile.'
      );
    }

    const cached = turnstileTokenRef.current;
    const widgetExpired =
      turnstileWidgetIdRef.current && window.turnstile?.isExpired
        ? Boolean(window.turnstile.isExpired(turnstileWidgetIdRef.current))
        : false;

    if (
      cached &&
      cached.token &&
      !widgetExpired &&
      Date.now() - cached.issuedAt < TURNSTILE_TOKEN_MAX_AGE_MS
    ) {
      turnstileTokenRef.current = null;
      return cached.token;
    }

    turnstileTokenRef.current = null;

    try {
      await loadTurnstileScriptOnce();
    } catch {
      // Chỉ cho phép fallback offline ở môi trường phát triển với khóa thử nghiệm Invisible mặc định
      if (
        !import.meta.env.PROD &&
        turnstileConfig.usingTestKey &&
        turnstileConfig.siteKey === TURNSTILE_INVISIBLE_TEST_SITE_KEY
      ) {
        return 'XXXX.DUMMY.TOKEN.XXXX';
      }
      throw new Error(
        'Không thể kết nối dịch vụ xác minh bảo mật Cloudflare. Vui lòng kiểm tra mạng và thử lại.'
      );
    }

    return new Promise<string>((resolve, reject) => {
      if (turnstilePendingRef.current) {
        window.clearTimeout(turnstilePendingRef.current.timerId);
        turnstilePendingRef.current = null;
      }

      const timerId = window.setTimeout(() => {
        turnstilePendingRef.current = null;
        turnstileInFlightRef.current = false;
        turnstileTokenRef.current = null;
        if (turnstileWidgetIdRef.current && window.turnstile) {
          try {
            window.turnstile.reset(turnstileWidgetIdRef.current);
          } catch {
            // ignore
          }
        }
        reject(
          new Error(
            'Quá thời gian xác minh bảo mật tự động. Vui lòng bấm Nhận mã OTP để thử lại.'
          )
        );
      }, TURNSTILE_VERIFY_TIMEOUT_MS);

      turnstilePendingRef.current = { resolve, reject, timerId };

      if (!turnstileWidgetIdRef.current) {
        const mounted = mountInvisibleTurnstileWidget();
        if (!mounted) {
          settlePendingTurnstile({
            error: new Error(
              'Không thể khởi tạo tiện ích xác minh bảo mật. Vui lòng tải lại trang và thử lại.'
            ),
          });
        }
      } else if (!turnstileInFlightRef.current) {
        try {
          turnstileInFlightRef.current = true;
          window.turnstile?.reset(turnstileWidgetIdRef.current);
        } catch {
          const remounted = mountInvisibleTurnstileWidget();
          if (!remounted) {
            settlePendingTurnstile({
              error: new Error(
                'Không thể làm mới phiên xác minh bảo mật. Vui lòng thử lại.'
              ),
            });
          }
        }
      }
    });
  };

  useEffect(() => {
    authService.getTurnstileConfig().then(setTurnstileConfig);
  }, []);

  useEffect(() => {
    if (
      activeTab !== 'phone' ||
      !turnstileConfig.enabled ||
      !turnstileConfig.siteKey
    ) {
      return;
    }

    let cancelled = false;
    loadTurnstileScriptOnce()
      .then(() => {
        if (cancelled) return;
        mountInvisibleTurnstileWidget();
      })
      .catch(() => {
        // Sẽ thử tải lại khi người dùng bấm Nhận mã OTP
      });

    return () => {
      cancelled = true;
      if (turnstilePendingRef.current) {
        window.clearTimeout(turnstilePendingRef.current.timerId);
        turnstilePendingRef.current = null;
      }
      turnstileInFlightRef.current = false;
      turnstileTokenRef.current = null;
      if (turnstileWidgetIdRef.current && window.turnstile) {
        try {
          window.turnstile.remove(turnstileWidgetIdRef.current);
        } catch {
          // ignore
        }
        turnstileWidgetIdRef.current = null;
      }
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeTab, turnstileConfig.enabled, turnstileConfig.siteKey]);

  useEffect(() => {
    if (countdown <= 0) return;
    const timer = setInterval(() => {
      setCountdown((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(timer);
  }, [countdown]);

  const handleRedirectAfterLogin = (role?: string) => {
    const fromPath = (location.state as { from?: string } | null)?.from;
    const destination = resolvePostLoginRedirect(role, fromPath);
    navigate(destination, { replace: true });
  };

  const normalizeVietnamPhoneInput = (raw: string): string => {
    const cleaned = raw.trim().replace(/[\s\-.()]+/g, '');
    if (cleaned.startsWith('+84')) {
      return '0' + cleaned.slice(3);
    }
    if (cleaned.startsWith('84') && cleaned.length === 11) {
      return '0' + cleaned.slice(2);
    }
    return cleaned;
  };

  const VIETNAM_MOBILE_REGEX =
    /^0(3[2-9]|5[25689]|7[06-9]|8[1-9]|9[0-9])[0-9]{7}$/;

  const handleSendOtp = async (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    if (isBusy) return;

    const cleanPhone = normalizeVietnamPhoneInput(phoneNumber);

    if (!VIETNAM_MOBILE_REGEX.test(cleanPhone)) {
      setErrorMessage(
        'Số điện thoại Việt Nam không hợp lệ (gồm 10 chữ số, đầu số 03, 05, 07, 08 hoặc 09).'
      );
      return;
    }

    if (cleanPhone !== phoneNumber) {
      setPhoneNumber(cleanPhone);
    }

    setErrorMessage(null);
    setSuccessNotice(null);

    let verifiedTurnstileToken = '';
    if (turnstileConfig.enabled) {
      setIsVerifyingTurnstile(true);
      try {
        verifiedTurnstileToken = await acquireTurnstileToken();
      } catch (err) {
        setErrorMessage(
          err instanceof Error
            ? err.message
            : 'Không thể hoàn tất xác minh bảo mật tự động. Vui lòng thử lại.'
        );
        return;
      } finally {
        setIsVerifyingTurnstile(false);
      }
    }

    setIsSendingOtp(true);
    try {
      const res = await authService.sendOtp(cleanPhone, verifiedTurnstileToken);
      setPhoneStep('enter-otp');
      setCountdown(60);
      setOtpDigits(['', '', '', '', '', '']);
      setSuccessNotice(
        res.message ||
          'Yêu cầu gửi mã OTP qua SMS đã được tiếp nhận. Vui lòng kiểm tra tin nhắn trên điện thoại.'
      );
      showToast('Yêu cầu gửi mã SMS OTP đã được tiếp nhận.', 'info');
      setTimeout(() => otpInputRefs.current[0]?.focus(), 120);
    } catch (err) {
      const msg = getApiErrorMessage(
        err,
        'Không thể gửi yêu cầu SMS OTP. Vui lòng thử lại.'
      );
      setErrorMessage(msg);
    } finally {
      setIsSendingOtp(false);
      // Mỗi token Turnstile chỉ xác minh 1 lần tại Backend -> làm mới ngầm cho lần gửi tiếp theo / gửi lại OTP
      refreshTurnstileInBackground();
    }
  };

  const handleVerifyOtp = async (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    if (isBusy) return;

    const cleanPhone = normalizeVietnamPhoneInput(phoneNumber);
    const otpCode = otpDigits.join('').trim();

    if (otpCode.length < 6) {
      setErrorMessage('Vui lòng nhập đủ 6 chữ số của mã xác thực.');
      return;
    }

    setIsVerifyingAuth(true);
    setErrorMessage(null);

    try {
      const res = await authService.verifyOtp(cleanPhone, otpCode);
      if (res.data?.user && res.data?.accessToken) {
        setAuth(res.data.user, res.data.accessToken);
        showToast(
          `Xin chào ${res.data.user.fullName || 'bạn'}, đăng nhập thành công!`,
          'success'
        );
        handleRedirectAfterLogin(res.data.user.role);
      }
    } catch (err) {
      const msg = getApiErrorMessage(
        err,
        'Mã xác thực không chính xác hoặc đã hết hạn.'
      );
      setErrorMessage(msg);
    } finally {
      setIsVerifyingAuth(false);
    }
  };

  const handleOtpDigitChange = (index: number, val: string) => {
    const cleanChar = val.replace(/\D/g, '').slice(-1);
    const nextDigits = [...otpDigits];
    nextDigits[index] = cleanChar;
    setOtpDigits(nextDigits);
    if (cleanChar && index < 5) {
      otpInputRefs.current[index + 1]?.focus();
    }
  };

  const handleOtpKeyDown = (
    index: number,
    e: React.KeyboardEvent<HTMLInputElement>
  ) => {
    if (e.key === 'Backspace' && !otpDigits[index] && index > 0) {
      otpInputRefs.current[index - 1]?.focus();
    }
  };

  const handleOtpPaste = (e: React.ClipboardEvent<HTMLInputElement>) => {
    e.preventDefault();
    const pasted = e.clipboardData.getData('text').replace(/\D/g, '').slice(0, 6);
    if (!pasted) return;
    const nextDigits = [...otpDigits];
    for (let i = 0; i < 6; i++) {
      nextDigits[i] = pasted[i] || '';
    }
    setOtpDigits(nextDigits);
    otpInputRefs.current[Math.min(pasted.length, 5)]?.focus();
  };

  const handleGoogleCredentialResponse = async (
    response: GoogleCredentialResponse
  ) => {
    const credential = response?.credential?.trim();
    if (!credential) {
      setErrorMessage('Không nhận được thông tin xác thực từ Google. Vui lòng thử lại.');
      return;
    }

    setIsVerifyingAuth(true);
    setErrorMessage(null);
    setSuccessNotice(null);

    try {
      const res = await authService.loginWithGoogle(credential);
      if (res.data?.user && res.data?.accessToken) {
        setAuth(res.data.user, res.data.accessToken);
        showToast(
          `Xin chào ${res.data.user.fullName || res.data.user.email}!`,
          'success'
        );
        handleRedirectAfterLogin(res.data.user.role);
      }
    } catch (err) {
      setErrorMessage(getApiErrorMessage(err, 'Đăng nhập bằng Google không thành công.'));
    } finally {
      setIsVerifyingAuth(false);
    }
  };

  const googleCallbackRef = useRef(handleGoogleCredentialResponse);
  googleCallbackRef.current = handleGoogleCredentialResponse;

  useEffect(() => {
    if (activeTab !== 'google' || !isGoogleConfigured) return;

    let cancelled = false;
    const container = googleButtonContainerRef.current;
    setGsiLoadError(null);

    loadGoogleGsiScriptOnce()
      .then(() => {
        if (cancelled) return;
        const googleId = window.google?.accounts?.id;
        if (!googleId || !container) return;

        googleId.initialize({
          client_id: rawGoogleClientId,
          callback: (res: GoogleCredentialResponse) => {
            googleCallbackRef.current(res);
          },
          auto_select: false,
          cancel_on_tap_outside: true,
          ux_mode: 'popup',
          context: 'signin',
        });

        container.innerHTML = '';
        const containerWidth = Math.min(
          Math.max(container.clientWidth || 360, 240),
          400
        );
        googleId.renderButton(container, {
          type: 'standard',
          theme: theme === 'dark' ? 'filled_black' : 'outline',
          size: 'large',
          text: 'signin_with',
          shape: 'pill',
          logo_alignment: 'left',
          width: containerWidth,
          locale: 'vi',
        });
      })
      .catch((err) => {
        if (cancelled) return;
        setGsiLoadError(
          err instanceof Error
            ? err.message
            : 'Không thể khởi tạo nút đăng nhập Google.'
        );
      });

    return () => {
      cancelled = true;
      if (container) {
        container.innerHTML = '';
      }
    };
  }, [activeTab, isGoogleConfigured, rawGoogleClientId, theme]);

  return (
    <div className="auth-viewport-shell w-full bg-layout text-fg flex items-stretch p-2 sm:p-3 lg:p-3.5 compact-h:p-2.5 tall:p-5 gap-3.5 compact-h:gap-3 tall:gap-5">
      <ToastViewport />

      {/* Left Column: Clean Login Card */}
      <div className="w-full lg:w-[428px] xl:w-[468px] shrink-0 min-h-0 flex flex-col justify-between rounded-3xl border border-line bg-container px-4 py-4 sm:px-7 sm:py-5 xl:px-8 xl:py-6 compact-h:px-6 compact-h:py-3.5 tall:p-9 shadow-sm">
        {/* Top bar */}
        <div className="shrink-0 flex items-center justify-between gap-2">
          <Link
            to="/"
            className="inline-flex items-center gap-2.5 no-underline group"
          >
            <div className="w-9 h-9 sm:w-10 sm:h-10 compact-h:w-9 compact-h:h-9 rounded-2xl bg-primary text-on-primary flex items-center justify-center shadow-button">
              <Smartphone className="w-5 h-5 text-accent" />
            </div>
            <div>
              <div className="font-extrabold text-fg text-section leading-none">
                MobileStore
              </div>
              <div className="text-[11.5px] text-fg-muted mt-0.5">
                Điện thoại & Phụ kiện chính hãng
              </div>
            </div>
          </Link>

          <button
            type="button"
            onClick={toggleTheme}
            aria-label="Đổi chế độ sáng tối"
            className="w-9 h-9 rounded-xl border border-line bg-muted hover:bg-hover flex items-center justify-center text-fg-muted hover:text-fg transition-colors cursor-pointer"
          >
            {theme === 'light' ? (
              <Moon className="w-4 h-4" />
            ) : (
              <Sun className="w-4 h-4 text-accent" />
            )}
          </button>
        </div>

        {/* Form Body */}
        <div className="my-auto py-3 compact-h:py-1.5 tall:py-5 max-w-md w-full mx-auto space-y-3.5 compact-h:space-y-2.5 tall:space-y-4">
          <div>
            <h1 className="m-0 text-[22px] sm:text-title compact-h:text-[22px] font-bold text-fg leading-tight">
              Đăng nhập
            </h1>
            <p className="m-0 mt-1 text-caption text-fg-muted">
              Đăng nhập nhanh bằng mã OTP qua số điện thoại hoặc tài khoản Google.
            </p>
          </div>

          {/* Channel Switcher */}
          <div className="grid grid-cols-2 p-1 rounded-2xl bg-muted/70 border border-line gap-1">
            <button
              type="button"
              onClick={() => {
                setActiveTab('phone');
                setErrorMessage(null);
                setSuccessNotice(null);
              }}
              className={`flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-caption font-semibold transition-all cursor-pointer ${
                activeTab === 'phone'
                  ? 'bg-container text-fg shadow-sm border border-line'
                  : 'text-fg-muted hover:text-fg'
              }`}
            >
              <Phone className="w-3.5 h-3.5" />
              <span>Số điện thoại</span>
            </button>

            <button
              type="button"
              onClick={() => {
                setActiveTab('google');
                setErrorMessage(null);
                setSuccessNotice(null);
              }}
              className={`flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-caption font-semibold transition-all cursor-pointer ${
                activeTab === 'google'
                  ? 'bg-container text-fg shadow-sm border border-line'
                  : 'text-fg-muted hover:text-fg'
              }`}
            >
              <Mail className="w-3.5 h-3.5" />
              <span>Tài khoản Google</span>
            </button>
          </div>

          {/* Alerts */}
          <AnimatePresence>
            {errorMessage && (
              <motion.div
                initial={{ opacity: 0, y: -4 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -4 }}
                className="px-3.5 py-2.5 compact-h:py-2 rounded-2xl bg-danger-tint border border-danger/30 text-danger text-caption flex items-start gap-2"
              >
                <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
                <span>{errorMessage}</span>
              </motion.div>
            )}

            {successNotice && (
              <motion.div
                initial={{ opacity: 0, y: -4 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -4 }}
                className="px-3.5 py-2.5 compact-h:py-2 rounded-2xl bg-success-tint border border-success/30 text-success text-caption flex items-start gap-2"
              >
                <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" />
                <span>{successNotice}</span>
              </motion.div>
            )}
          </AnimatePresence>

          {/* Tab 1: Phone OTP */}
          {activeTab === 'phone' ? (
            <div>
              {phoneStep === 'enter-phone' ? (
                <form
                  onSubmit={handleSendOtp}
                  className="space-y-3.5 compact-h:space-y-2.5 tall:space-y-4"
                >
                  <div>
                    <label className="block text-caption font-semibold text-fg mb-1.5">
                      Số điện thoại của bạn
                    </label>
                    <div className="relative flex items-center">
                      <span className="absolute left-3.5 text-fg-subtle text-caption mono font-semibold border-r border-line pr-2.5 pointer-events-none">
                        +84
                      </span>
                      <input
                        type="tel"
                        inputMode="numeric"
                        maxLength={13}
                        value={phoneNumber}
                        onChange={(e) => {
                          const raw = e.target.value;
                          const digitsOnly = raw.replace(/\D/g, '');
                          const normalized = digitsOnly.startsWith('84') && digitsOnly.length === 11
                            ? '0' + digitsOnly.slice(2)
                            : digitsOnly.slice(0, 10);
                          setPhoneNumber(normalized);
                        }}
                        placeholder="Nhập số điện thoại 10 số"
                        autoFocus
                        disabled={isBusy}
                        className="w-full h-11 pl-16 pr-3.5 rounded-xl border border-line bg-muted/40 focus:bg-container focus:border-fg text-meta text-fg outline-none transition-colors mono"
                      />
                    </div>
                  </div>

                  <button
                    type="submit"
                    disabled={isBusy || phoneNumber.length < 10}
                    className="w-full h-11 rounded-2xl bg-primary text-on-primary font-semibold text-meta shadow-button hover:opacity-95 disabled:opacity-45 disabled:cursor-not-allowed flex items-center justify-center gap-2 transition-opacity cursor-pointer"
                  >
                    {isVerifyingTurnstile ? (
                      <>
                        <Loader2 className="w-4 h-4 animate-spin" />
                        <span>Đang xác minh bảo mật...</span>
                      </>
                    ) : isSendingOtp ? (
                      <>
                        <Loader2 className="w-4 h-4 animate-spin" />
                        <span>Đang gửi tin nhắn SMS...</span>
                      </>
                    ) : (
                      <>
                        <span>Nhận mã OTP</span>
                        <ArrowRight className="w-4 h-4" />
                      </>
                    )}
                  </button>
                </form>
              ) : (
                <form
                  onSubmit={handleVerifyOtp}
                  className="space-y-3.5 compact-h:space-y-2.5 tall:space-y-4"
                >
                  <div className="flex items-center justify-between text-caption">
                    <span className="text-fg-muted">
                      Mã gửi đến <strong className="mono text-fg">{phoneNumber}</strong>
                    </span>
                    <button
                      type="button"
                      disabled={isBusy}
                      onClick={() => {
                        setPhoneStep('enter-phone');
                        setOtpDigits(['', '', '', '', '', '']);
                        setErrorMessage(null);
                        setSuccessNotice(null);
                      }}
                      className="inline-flex items-center gap-1 font-semibold text-accent-strong hover:underline disabled:opacity-50 cursor-pointer"
                    >
                      <ArrowLeft className="w-3.5 h-3.5" />
                      <span>Đổi số khác</span>
                    </button>
                  </div>

                  <div className="grid grid-cols-6 gap-2">
                    {otpDigits.map((digit, idx) => (
                      <input
                        key={idx}
                        ref={(el) => {
                          otpInputRefs.current[idx] = el;
                        }}
                        type="text"
                        inputMode="numeric"
                        maxLength={1}
                        value={digit}
                        onChange={(e) => handleOtpDigitChange(idx, e.target.value)}
                        onKeyDown={(e) => handleOtpKeyDown(idx, e)}
                        onPaste={idx === 0 ? handleOtpPaste : undefined}
                        disabled={isBusy}
                        className="h-11 sm:h-12 text-center rounded-xl border border-line-strong bg-muted/40 focus:bg-container focus:border-fg mono text-title font-bold text-fg outline-none transition-colors"
                      />
                    ))}
                  </div>

                  <button
                    type="submit"
                    disabled={isBusy || otpDigits.join('').length < 6}
                    className="w-full h-11 rounded-2xl bg-primary text-on-primary font-semibold text-meta shadow-button hover:opacity-95 disabled:opacity-45 disabled:cursor-not-allowed flex items-center justify-center gap-2 transition-opacity cursor-pointer"
                  >
                    {isVerifyingAuth ? (
                      <>
                        <Loader2 className="w-4 h-4 animate-spin" />
                        <span>Đang xác thực...</span>
                      </>
                    ) : (
                      <span>Xác nhận đăng nhập</span>
                    )}
                  </button>

                  <div className="text-center text-caption text-fg-muted">
                    {countdown > 0 ? (
                      <span>
                        Gửi lại mã sau <strong className="mono text-fg">{countdown}s</strong>
                      </span>
                    ) : (
                      <button
                        type="button"
                        onClick={() => handleSendOtp()}
                        disabled={isBusy}
                        className="inline-flex items-center gap-1.5 font-semibold text-accent-strong hover:underline disabled:opacity-50 disabled:no-underline disabled:cursor-not-allowed cursor-pointer"
                      >
                        <RefreshCw
                          className={`w-3.5 h-3.5 ${
                            isVerifyingTurnstile || isSendingOtp ? 'animate-spin' : ''
                          }`}
                        />
                        <span>
                          {isVerifyingTurnstile
                            ? 'Đang xác minh bảo mật...'
                            : isSendingOtp
                            ? 'Đang gửi lại tin nhắn SMS...'
                            : 'Gửi lại mã OTP'}
                        </span>
                      </button>
                    )}
                  </div>
                </form>
              )}

              {/* Điểm gắn widget bảo mật ẩn (Cloudflare Turnstile Invisible) */}
              {turnstileConfig.enabled && <div ref={turnstileContainerRef} />}
            </div>
          ) : (
            /* Tab 2: Google Login */
            <div className="space-y-3 py-1">
              {isGoogleConfigured ? (
                <div className="rounded-2xl border border-line bg-muted/30 p-4 flex flex-col items-center justify-center gap-2.5 min-h-[104px]">
                  <div
                    ref={googleButtonContainerRef}
                    className="w-full flex justify-center"
                  />
                  {gsiLoadError && (
                    <p className="m-0 text-caption text-danger text-center">
                      {gsiLoadError}
                    </p>
                  )}
                </div>
              ) : (
                <div className="rounded-2xl border border-warning/30 bg-warning-tint p-4 text-caption text-warning">
                  Đăng nhập Google hiện đang tạm bảo trì cấu hình. Vui lòng sử dụng
                  đăng nhập bằng số điện thoại.
                </div>
              )}
            </div>
          )}
        </div>

        {/* Bottom link back to store */}
        <div className="shrink-0 pt-3 compact-h:pt-2.5 border-t border-line flex items-center justify-between text-caption text-fg-muted">
          <Link
            to="/"
            className="inline-flex items-center gap-1.5 font-semibold text-fg hover:text-accent-strong no-underline"
          >
            <ArrowLeft className="w-3.5 h-3.5" />
            <span>Quay lại cửa hàng</span>
          </Link>
          <span>Hỗ trợ: 1800 6868</span>
        </div>
      </div>

      {/* Right Column: Animated Brand Showcase Panel */}
      <LoginShowcasePanel />
    </div>
  );
};
