import React, { useCallback, useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Bell, BellRing, CheckCheck } from 'lucide-react';
import { useAuthStore } from '@/store/useAuthStore';
import { useUiStore } from '@/store/useUiStore';
import {
  promotionAndLoyaltyService,
  UserNotificationItem,
} from '@/services/promotionAndLoyaltyService';
import { formatDateTimeVi } from '@/utils/formatters';

export const NotificationBell: React.FC = () => {
  const user = useAuthStore((s) => s.user);
  const showToast = useUiStore((s) => s.showToast);
  const navigate = useNavigate();

  const [open, setOpen] = useState(false);
  const [unreadCount, setUnreadCount] = useState(0);
  const [items, setItems] = useState<UserNotificationItem[]>([]);
  const [pushEnabled, setPushEnabled] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);

  const loadNotifications = useCallback(async () => {
    if (!user) return;
    try {
      const res = await promotionAndLoyaltyService.getMyNotifications();
      setUnreadCount(res.unreadCount || 0);
      setItems(res.items || []);
    } catch {
      // Bỏ qua lỗi nền khi tải chuông thông báo
    }
  }, [user]);

  useEffect(() => {
    if (!user) {
      setUnreadCount(0);
      setItems([]);
      return;
    }
    loadNotifications();
    const timer = window.setInterval(loadNotifications, 30000);
    return () => window.clearInterval(timer);
  }, [user, loadNotifications]);

  useEffect(() => {
    if (!open) return;
    const handleOutside = (e: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener('mousedown', handleOutside);
    return () => document.removeEventListener('mousedown', handleOutside);
  }, [open]);

  if (!user) return null;

  const handleEnablePush = async () => {
    try {
      if ('serviceWorker' in navigator) {
        await navigator.serviceWorker.register('/sw.js');
      }
      if ('Notification' in window && Notification.permission === 'default') {
        await Notification.requestPermission();
      }
      const pseudoEndpoint = `${window.location.origin}/pwa-push/${user.id}/${navigator.userAgent.slice(0, 24)}`;
      await promotionAndLoyaltyService.registerPushSubscription({
        endpoint: pseudoEndpoint,
        p256dhKey: btoa(`p256dh-user-${user.id}`).slice(0, 32),
        authKey: btoa(`auth-user-${user.id}`).slice(0, 24),
        userAgent: navigator.userAgent.slice(0, 240),
      });
      setPushEnabled(true);
      showToast('Đã bật thông báo trạng thái đơn hàng trên trình duyệt này.', 'success');
    } catch {
      showToast('Không thể đăng ký thông báo trình duyệt lúc này.', 'warning');
    }
  };

  const handleClickItem = async (item: UserNotificationItem) => {
    if (!item.isRead) {
      try {
        await promotionAndLoyaltyService.markNotificationRead(item.id);
        setUnreadCount((c) => Math.max(0, c - 1));
        setItems((prev) =>
          prev.map((n) => (n.id === item.id ? { ...n, isRead: true } : n))
        );
      } catch {
        // ignore
      }
    }
    setOpen(false);
    if (item.actionUrl) {
      navigate(item.actionUrl);
    } else if (user.role === 'CUSTOMER') {
      navigate('/orders');
    }
  };

  const handleMarkAllRead = async () => {
    try {
      await promotionAndLoyaltyService.markAllNotificationsRead();
      setUnreadCount(0);
      setItems((prev) => prev.map((n) => ({ ...n, isRead: true })));
    } catch {
      // ignore
    }
  };

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        onClick={() => {
          const next = !open;
          setOpen(next);
          if (next) loadNotifications();
        }}
        aria-label="Thông báo đơn hàng"
        title="Thông báo đơn hàng"
        className="relative w-10 h-10 rounded-xl border border-line bg-container hover:bg-hover flex items-center justify-center text-fg-muted hover:text-fg transition-colors cursor-pointer"
      >
        <Bell className="w-4 h-4" />
        {unreadCount > 0 && (
          <span className="absolute -top-1 -right-1 min-w-[18px] h-[18px] px-1 rounded-full bg-danger text-white text-[10px] font-bold flex items-center justify-center mono">
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        )}
      </button>

      {open && (
        <div className="absolute right-0 mt-2 w-80 sm:w-96 rounded-2xl border border-line bg-container shadow-pop z-50 overflow-hidden">
          <div className="px-4 py-3 border-b border-line flex items-center justify-between gap-2 bg-muted/40">
            <div>
              <div className="text-caption font-bold text-fg">Thông báo của bạn</div>
              <div className="text-[11px] text-fg-muted">
                Cập nhật đơn hàng, nhận máy tại quầy và ưu đãi
              </div>
            </div>
            {unreadCount > 0 && (
              <button
                type="button"
                onClick={handleMarkAllRead}
                className="inline-flex items-center gap-1 text-[11.5px] font-semibold text-accent-strong hover:underline cursor-pointer"
              >
                <CheckCheck className="w-3.5 h-3.5" />
                <span>Đọc tất cả</span>
              </button>
            )}
          </div>

          {!pushEnabled && (
            <div className="px-4 py-2.5 bg-accent-tint/50 border-b border-line flex items-center justify-between gap-2">
              <span className="text-[11.5px] text-fg">
                Nhận thông báo ngay khi máy sẵn sàng tại cửa hàng
              </span>
              <button
                type="button"
                onClick={handleEnablePush}
                className="shrink-0 inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-primary text-on-primary text-[11px] font-semibold cursor-pointer"
              >
                <BellRing className="w-3 h-3" />
                <span>Bật thông báo</span>
              </button>
            </div>
          )}

          <div className="max-h-80 overflow-y-auto divide-y divide-line">
            {items.length === 0 ? (
              <div className="p-6 text-center text-caption text-fg-muted">
                Chưa có thông báo mới nào.
              </div>
            ) : (
              items.slice(0, 15).map((item) => (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => handleClickItem(item)}
                  className={`w-full text-left px-4 py-3 hover:bg-hover transition-colors cursor-pointer flex flex-col gap-1 ${
                    !item.isRead ? 'bg-accent-tint/30' : ''
                  }`}
                >
                  <div className="flex items-start justify-between gap-2">
                    <span className="text-[13px] font-semibold text-fg leading-snug">
                      {item.title}
                    </span>
                    {!item.isRead && (
                      <span className="w-2 h-2 rounded-full bg-accent-strong shrink-0 mt-1" />
                    )}
                  </div>
                  <p className="m-0 text-[12px] text-fg-muted line-clamp-2">{item.body}</p>
                  <span className="text-[10.5px] text-fg-subtle mono">
                    {formatDateTimeVi(item.createdAt)}
                  </span>
                </button>
              ))
            )}
          </div>
        </div>
      )}
    </div>
  );
};
