import { create } from 'zustand';
import { User } from '@/types/models';
import { RoleType } from '@/types/enums';
import { authService } from '@/services/authService';
import { useCartStore } from '@/store/useCartStore';

export interface AuthUser extends User {
  username: string;
  roleBadge: string;
  department: string;
}

export function normalizeUser(
  raw: Partial<User> & { fullName?: string; role?: RoleType }
): AuthUser {
  const role: RoleType = (raw.role as RoleType) || 'CUSTOMER';
  const roleBadge =
    role === 'ADMIN'
      ? 'Quản trị viên'
      : role === 'STAFF'
      ? 'Nhân viên cửa hàng'
      : 'Khách hàng';

  const cleanEmail =
    typeof raw.email === 'string' && raw.email.trim().length > 0
      ? raw.email.trim()
      : undefined;

  const cleanPhone =
    typeof raw.phoneNumber === 'string' && raw.phoneNumber.trim().length > 0
      ? raw.phoneNumber.trim()
      : undefined;

  const cleanAvatarUrl =
    typeof raw.avatarUrl === 'string' && raw.avatarUrl.trim().length > 0
      ? raw.avatarUrl.trim()
      : undefined;

  const accountType: 'PHONE' | 'GOOGLE' =
    raw.accountType === 'GOOGLE' || raw.accountType === 'PHONE'
      ? raw.accountType
      : raw.googleSub || (cleanEmail && !cleanPhone)
      ? 'GOOGLE'
      : 'PHONE';

  const cleanFullName =
    typeof raw.fullName === 'string' && raw.fullName.trim().length > 0
      ? raw.fullName.trim()
      : cleanEmail
      ? cleanEmail.split('@')[0]
      : 'Người dùng';

  const username =
    raw.username ||
    cleanPhone ||
    (cleanEmail ? cleanEmail.split('@')[0] : `user_${raw.id || 'guest'}`);

  const department =
    raw.department ||
    raw.storeName ||
    (raw.storeId
      ? `Cửa hàng #${raw.storeId}`
      : role === 'ADMIN'
      ? 'Quản trị hệ thống'
      : 'Tài khoản mua hàng');

  return {
    id: raw.id || 0,
    fullName: cleanFullName,
    role,
    roleBadge,
    username,
    department,
    accountType,
    phoneNumber: accountType === 'PHONE' ? cleanPhone : undefined,
    isPhoneVerified: raw.isPhoneVerified ?? !!cleanPhone,
    email: accountType === 'GOOGLE' ? cleanEmail : undefined,
    isEmailVerified: raw.isEmailVerified ?? !!cleanEmail,
    dateOfBirth: raw.dateOfBirth ?? null,
    googleSub: raw.googleSub,
    employeeCode: raw.employeeCode,
    jobTitle: raw.jobTitle,
    storeId: raw.storeId,
    storeName: raw.storeName,
    status: raw.status || 'ACTIVE',
    avatarUrl: cleanAvatarUrl,
    loyaltyTierId: raw.loyaltyTierId,
    loyaltyPoints: raw.loyaltyPoints ?? 0,
  };
}

interface AuthState {
  user: AuthUser | null;
  accessToken: string | null;
  isLoading: boolean;
  welcomePortalActive: boolean;

  setAuth: (user: Partial<User>, token: string, showWelcome?: boolean) => void;
  updateUserLocal: (user: Partial<User>) => void;
  clearAuth: () => void;
  initializeAuth: () => Promise<void>;
  dismissWelcomePortal: () => void;
  logout: () => Promise<void>;
}

let savedToken: string | null = null;
let savedUser: AuthUser | null = null;
if (typeof window !== 'undefined') {
  const rawToken = localStorage.getItem('auth_token');
  if (rawToken && rawToken.startsWith('demo-jwt-')) {
    localStorage.removeItem('auth_token');
    localStorage.removeItem('auth_user');
  } else if (rawToken) {
    savedToken = rawToken;
    try {
      const raw = localStorage.getItem('auth_user');
      if (raw) {
        savedUser = normalizeUser(JSON.parse(raw));
      }
    } catch {
      savedUser = null;
    }
  }
}

export const useAuthStore = create<AuthState>((set, get) => ({
  user: savedUser,
  accessToken: savedToken,
  isLoading: false,
  welcomePortalActive: false,

  setAuth: (rawUser, token, showWelcome = true) => {
    const currentUser = get().user;
    const mergedRaw: Partial<User> = {
      ...rawUser,
      fullName:
        rawUser.fullName && rawUser.fullName.trim().length > 0
          ? rawUser.fullName
          : currentUser && currentUser.id === rawUser.id
          ? currentUser.fullName
          : rawUser.fullName,
      avatarUrl:
        rawUser.avatarUrl && rawUser.avatarUrl.trim().length > 0
          ? rawUser.avatarUrl
          : currentUser && currentUser.id === rawUser.id
          ? currentUser.avatarUrl
          : rawUser.avatarUrl,
    };
    const user = normalizeUser(mergedRaw);
    localStorage.setItem('auth_token', token);
    localStorage.setItem('auth_user', JSON.stringify(user));
    set({
      user,
      accessToken: token,
      welcomePortalActive: showWelcome,
    });
    if (user.role === 'CUSTOMER') {
      useCartStore.getState().fetchCart();
    } else {
      useCartStore.getState().resetLocalCart();
    }
  },

  updateUserLocal: (partialUser) => {
    const current = get().user;
    if (!current) return;
    const next = normalizeUser({ ...current, ...partialUser });
    localStorage.setItem('auth_user', JSON.stringify(next));
    set({ user: next });
  },

  clearAuth: () => {
    localStorage.removeItem('auth_token');
    localStorage.removeItem('auth_user');
    set({ user: null, accessToken: null, welcomePortalActive: false });
    useCartStore.getState().resetLocalCart();
  },

  initializeAuth: async () => {
    const token = localStorage.getItem('auth_token');
    if (!token) return;

    if (token.startsWith('demo-jwt-')) {
      get().clearAuth();
      return;
    }

    set({ isLoading: true });
    try {
      const res = await authService.getCurrentUser();
      if (res.data) {
        const currentUser = get().user;
        const mergedRaw: Partial<User> = {
          ...res.data,
          fullName:
            res.data.fullName && res.data.fullName.trim().length > 0
              ? res.data.fullName
              : currentUser && currentUser.id === res.data.id
              ? currentUser.fullName
              : res.data.fullName,
          avatarUrl:
            res.data.avatarUrl && res.data.avatarUrl.trim().length > 0
              ? res.data.avatarUrl
              : currentUser && currentUser.id === res.data.id
              ? currentUser.avatarUrl
              : res.data.avatarUrl,
        };
        const user = normalizeUser(mergedRaw);
        localStorage.setItem('auth_user', JSON.stringify(user));
        set({ user, accessToken: token });
        if (user.role === 'CUSTOMER') {
          await useCartStore.getState().fetchCart();
        } else {
          useCartStore.getState().resetLocalCart();
        }
      }
    } catch (err) {
      console.warn('[Auth] Phiên đăng nhập đã hết hạn:', err);
      get().clearAuth();
    } finally {
      set({ isLoading: false });
    }
  },

  dismissWelcomePortal: () => set({ welcomePortalActive: false }),

  logout: async () => {
    const token = get().accessToken;
    if (token) {
      try {
        await authService.logout();
      } catch (err) {
        console.warn('[Auth] Lỗi khi đăng xuất:', err);
      }
    }
    get().clearAuth();
  },
}));
