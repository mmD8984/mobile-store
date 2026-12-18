/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {
      screens: {
        'compact-h': { raw: '(min-width: 1024px) and (max-height: 700px)' },
        tall: { raw: '(min-width: 1024px) and (min-height: 860px)' },
      },
      fontFamily: {
        sans: ['"Inter"', 'system-ui', '-apple-system', '"Segoe UI"', 'Roboto', 'sans-serif'],
        mono: ['"Roboto Mono"', 'ui-monospace', 'SFMono-Regular', 'Consolas', 'monospace'],
      },
      colors: {
        layout: 'var(--erp-page)',
        container: 'var(--erp-card)',
        muted: 'var(--erp-muted)',
        hover: 'var(--erp-hover)',
        fg: {
          DEFAULT: 'var(--erp-fg)',
          muted: 'var(--erp-fg-muted)',
          subtle: 'var(--erp-fg-subtle)',
        },
        line: {
          DEFAULT: 'var(--erp-line)',
          strong: 'var(--erp-line-strong)',
        },
        primary: {
          DEFAULT: 'var(--erp-action)',
          hover: 'var(--erp-action-hover)',
        },
        'on-primary': 'var(--erp-on-action)',
        accent: {
          DEFAULT: 'var(--erp-accent)',
          tint: 'var(--erp-accent-tint)',
          mid: 'var(--erp-accent-mid)',
          strong: 'var(--erp-accent-strong)',
        },
        'on-accent': 'var(--erp-on-accent)',
        link: 'var(--erp-link)',
        danger: {
          DEFAULT: 'var(--erp-danger)',
          tint: 'var(--erp-danger-tint)',
        },
        warning: {
          DEFAULT: 'var(--erp-warning)',
          tint: 'var(--erp-warning-tint)',
        },
        success: {
          DEFAULT: 'var(--erp-success)',
          tint: 'var(--erp-success-tint)',
        },
        info: {
          DEFAULT: 'var(--erp-info)',
          tint: 'var(--erp-info-tint)',
        },
        brand: {
          50: '#eff6ff',
          100: '#dbeafe',
          500: '#3b82f6',
          600: '#2563eb',
          700: '#1d4ed8',
          900: '#1e3a8a',
        },
      },
      boxShadow: {
        pop: 'var(--erp-shadow-pop)',
        button: 'var(--erp-shadow-button)',
      },
      animation: {
        'auth-rise': 'auth-rise 0.4s cubic-bezier(0.16, 1, 0.3, 1) both',
        'auth-float': 'auth-float 6s ease-in-out infinite',
        'auth-ripple': 'auth-ripple 5s ease-out infinite',
        'auth-wave': 'auth-wave 14s linear infinite',
        'auth-bubble': 'auth-bubble 7s ease-in infinite',
      },
      keyframes: {
        'auth-rise': {
          '0%': { opacity: '0', transform: 'translateY(8px)' },
          '100%': { opacity: '1', transform: 'translateY(0)' },
        },
        'auth-float': {
          '0%, 100%': { transform: 'translateY(0)' },
          '50%': { transform: 'translateY(-10px)' },
        },
        'auth-ripple': {
          '0%': { opacity: '0', transform: 'translate(-50%, -50%) scale(0.7)' },
          '30%': { opacity: '1' },
          '100%': { opacity: '0', transform: 'translate(-50%, -50%) scale(1.15)' },
        },
        'auth-wave': {
          '0%': { transform: 'translateX(0)' },
          '100%': { transform: 'translateX(-50%)' },
        },
        'auth-bubble': {
          '0%': { opacity: '0', transform: 'translateY(0) scale(0.6)' },
          '15%': { opacity: '0.85' },
          '100%': { opacity: '0', transform: 'translateY(-300px) scale(1)' },
        },
      },
    },
  },
  plugins: [],
};
