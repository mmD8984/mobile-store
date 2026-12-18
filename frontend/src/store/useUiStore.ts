import { create } from 'zustand';

export type ThemeMode = 'light' | 'dark';
export type DensityMode = 'comfortable' | 'compact';

export interface ToastItem {
  id: number;
  message: string;
  type: 'success' | 'info' | 'warning';
}

interface UiState {
  theme: ThemeMode;
  density: DensityMode;
  sidebarCollapsed: boolean;
  settingsModalOpen: boolean;
  toast: ToastItem | null;
  setTheme: (theme: ThemeMode) => void;
  toggleTheme: () => void;
  setDensity: (density: DensityMode) => void;
  toggleSidebar: () => void;
  setSettingsModalOpen: (open: boolean) => void;
  showToast: (message: string, type?: 'success' | 'info' | 'warning') => void;
  clearToast: () => void;
}

const applyDomTheme = (theme: ThemeMode, density: DensityMode) => {
  if (typeof document === 'undefined') return;
  document.documentElement.dataset.theme = theme;
  document.documentElement.dataset.density = density;
};

export const useUiStore = create<UiState>((set, get) => ({
  theme: 'light',
  density: 'comfortable',
  sidebarCollapsed: false,
  settingsModalOpen: false,
  toast: null,

  setTheme: (theme) => {
    applyDomTheme(theme, get().density);
    set({ theme });
  },

  toggleTheme: () => {
    const next = get().theme === 'light' ? 'dark' : 'light';
    applyDomTheme(next, get().density);
    set({ theme: next });
  },

  setDensity: (density) => {
    applyDomTheme(get().theme, density);
    set({ density });
  },

  toggleSidebar: () => set((state) => ({ sidebarCollapsed: !state.sidebarCollapsed })),

  setSettingsModalOpen: (settingsModalOpen) => set({ settingsModalOpen }),

  showToast: (message, type = 'success') => {
    const id = Date.now();
    set({ toast: { id, message, type } });
    setTimeout(() => {
      if (get().toast?.id === id) {
        set({ toast: null });
      }
    }, 3200);
  },

  clearToast: () => set({ toast: null }),
}));
