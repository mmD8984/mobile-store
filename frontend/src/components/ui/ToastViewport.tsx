import React, { useEffect, useState } from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import { useUiStore } from '@/store/useUiStore';

export const ToastViewport: React.FC = () => {
  const toast = useUiStore((s) => s.toast);

  return (
    <AnimatePresence>
      {toast && (
        <motion.div
          key={toast.id}
          initial={{ opacity: 0, y: -16, scale: 0.96 }}
          animate={{ opacity: 1, y: 0, scale: 1 }}
          exit={{ opacity: 0, y: -12, scale: 0.96 }}
          transition={{ duration: 0.2, ease: [0.16, 1, 0.3, 1] }}
          className="fixed top-4 right-4 z-[100] flex items-center gap-2.5 px-4 py-3 rounded-2xl border border-line bg-container shadow-pop text-meta text-fg max-w-md"
        >
          <span
            className={`w-2.5 h-2.5 rounded-full shrink-0 ${
              toast.type === 'warning'
                ? 'bg-warning'
                : toast.type === 'info'
                ? 'bg-info'
                : 'bg-accent-strong'
            }`}
          />
          <span className="font-medium">{toast.message}</span>
        </motion.div>
      )}
    </AnimatePresence>
  );
};

export interface UserAvatarProps {
  avatarUrl?: string | null;
  fullName?: string | null;
  className?: string;
  textClassName?: string;
}

export const UserAvatar: React.FC<UserAvatarProps> = ({
  avatarUrl,
  fullName,
  className = 'w-8 h-8 rounded-xl',
  textClassName = 'text-caption',
}) => {
  const [imageFailed, setImageFailed] = useState(false);
  const cleanUrl = avatarUrl?.trim() || '';

  useEffect(() => {
    setImageFailed(false);
  }, [cleanUrl]);

  const initial = (fullName || '').trim().charAt(0).toUpperCase() || 'U';

  if (cleanUrl && !imageFailed) {
    return (
      <img
        src={cleanUrl}
        alt={fullName || 'Ảnh đại diện'}
        referrerPolicy="no-referrer"
        onError={() => setImageFailed(true)}
        className={`${className} object-cover border border-line shrink-0`}
      />
    );
  }

  return (
    <div
      aria-label={fullName || 'Ảnh đại diện'}
      className={`${className} bg-primary text-on-primary flex items-center justify-center font-bold ${textClassName} mono shrink-0 select-none`}
    >
      {initial}
    </div>
  );
};
