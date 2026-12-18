import React, { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
import {
  ChevronDown,
  LogIn,
  LogOut,
  Package,
  ShieldCheck,
  Store as StoreIcon,
  User as UserIcon,
} from 'lucide-react';
import { useAuthStore } from '@/store/useAuthStore';
import { useUiStore } from '@/store/useUiStore';
import { UserAvatar } from '@/components/ui/ToastViewport';
import { getDefaultHomeByRole } from '@/utils/navigation';

export const AccountMenu: React.FC = () => {
  const navigate = useNavigate();
  const { user, logout } = useAuthStore();
  const showToast = useUiStore((s) => s.showToast);

  const [open, setOpen] = useState(false);
  const menuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handleOutside = (e: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setOpen(false);
      }
    };
    document.addEventListener('mousedown', handleOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, []);

  if (!user) {
    return (
      <Link
        to="/login"
        className="inline-flex items-center gap-2 h-10 px-3 sm:px-3.5 rounded-xl border border-line-strong bg-container hover:bg-hover text-caption font-semibold text-fg no-underline transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
      >
        <LogIn className="w-4 h-4 text-accent-strong shrink-0" />
        <span className="hidden sm:inline">Đăng nhập</span>
      </Link>
    );
  }

  return (
    <div className="relative" ref={menuRef}>
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-expanded={open}
        aria-haspopup="menu"
        aria-label="Menu tài khoản cá nhân"
        className="inline-flex items-center gap-2 h-10 pl-1.5 pr-2.5 sm:pr-3 rounded-xl border border-line bg-container hover:bg-hover transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
      >
        <UserAvatar
          avatarUrl={user.avatarUrl}
          fullName={user.fullName}
          className="w-7 h-7 rounded-lg"
        />
        <div className="hidden lg:block text-left leading-tight max-w-[130px]">
          <div className="text-[10.5px] text-fg-muted font-medium truncate">
            Tài khoản
          </div>
          <div className="text-[12px] font-bold text-fg truncate">
            {user.fullName}
          </div>
        </div>
        <ChevronDown
          className={`w-3.5 h-3.5 text-fg-subtle transition-transform duration-150 ${
            open ? 'rotate-180' : ''
          }`}
        />
      </button>

      <AnimatePresence>
        {open && (
          <motion.div
            role="menu"
            initial={{ opacity: 0, y: 6, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 4, scale: 0.97 }}
            transition={{ duration: 0.15, ease: [0.16, 1, 0.3, 1] }}
            className="absolute right-0 mt-2 w-64 rounded-2xl border border-line bg-container shadow-pop p-2 z-50"
          >
            <div className="px-3 py-2.5 border-b border-line mb-1 flex items-center gap-2.5">
              <UserAvatar
                avatarUrl={user.avatarUrl}
                fullName={user.fullName}
                className="w-9 h-9 rounded-xl"
              />
              <div className="min-w-0 flex-1">
                <div className="text-caption font-bold text-fg truncate">
                  {user.fullName}
                </div>
                <div className="text-[11.5px] text-fg-muted truncate">
                  {user.phoneNumber || user.email || user.roleBadge}
                </div>
              </div>
            </div>

            {user.role === 'CUSTOMER' ? (
              <div className="space-y-0.5">
                <Link
                  role="menuitem"
                  to="/account"
                  onClick={() => setOpen(false)}
                  className="flex items-center gap-2.5 px-3 py-2 rounded-xl text-caption font-medium text-fg hover:bg-hover no-underline transition-colors"
                >
                  <UserIcon className="w-4 h-4 text-accent-strong shrink-0" />
                  <span>Hồ sơ &amp; Sổ địa chỉ</span>
                </Link>
                <Link
                  role="menuitem"
                  to="/orders"
                  onClick={() => setOpen(false)}
                  className="flex items-center gap-2.5 px-3 py-2 rounded-xl text-caption font-medium text-fg hover:bg-hover no-underline transition-colors"
                >
                  <Package className="w-4 h-4 text-fg-muted shrink-0" />
                  <span>Đơn hàng của tôi</span>
                </Link>
                <Link
                  role="menuitem"
                  to="/warranty"
                  onClick={() => setOpen(false)}
                  className="flex items-center gap-2.5 px-3 py-2 rounded-xl text-caption font-medium text-fg hover:bg-hover no-underline transition-colors"
                >
                  <ShieldCheck className="w-4 h-4 text-fg-muted shrink-0" />
                  <span>Tra cứu bảo hành IMEI</span>
                </Link>
              </div>
            ) : (
              <Link
                role="menuitem"
                to={getDefaultHomeByRole(user.role)}
                onClick={() => setOpen(false)}
                className="flex items-center gap-2.5 px-3 py-2 rounded-xl text-caption font-semibold text-fg hover:bg-hover no-underline transition-colors"
              >
                <StoreIcon className="w-4 h-4 text-accent-strong shrink-0" />
                <span>Vào khu vực {user.roleBadge}</span>
              </Link>
            )}

            <div className="pt-1 mt-1 border-t border-line">
              <button
                role="menuitem"
                type="button"
                onClick={async () => {
                  setOpen(false);
                  await logout();
                  showToast('Đã đăng xuất tài khoản.', 'info');
                  navigate('/');
                }}
                className="w-full flex items-center gap-2.5 px-3 py-2 rounded-xl text-caption font-semibold text-danger hover:bg-danger-tint transition-colors cursor-pointer"
              >
                <LogOut className="w-4 h-4 shrink-0" />
                <span>Đăng xuất</span>
              </button>
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
};
