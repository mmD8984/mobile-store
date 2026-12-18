import { create } from 'zustand';

export type ThemeMode = 'light' | 'dark';

export interface ToastItem {
  id: number;
  message: string;
  type: 'success' | 'info' | 'warning';
}

interface UiState {
  theme: ThemeMode;
  toast: ToastItem | null;
  toggleTheme: () => void;
  showToast: (message: string, type?: 'success' | 'info' | 'warning') => void;
}

const applyDomTheme = (theme: ThemeMode) => {
  if (typeof document === 'undefined') return;
  document.documentElement.dataset.theme = theme;
};

export const useUiStore = create<UiState>((set, get) => ({
  theme: 'light',
  toast: null,

  toggleTheme: () => {
    const next = get().theme === 'light' ? 'dark' : 'light';
    applyDomTheme(next);
    set({ theme: next });
  },

  showToast: (message, type = 'success') => {
    const id = Date.now();
    set({ toast: { id, message, type } });
    setTimeout(() => {
      if (get().toast?.id === id) {
        set({ toast: null });
      }
    }, 3200);
  },
}));
