import React from 'react';
import { AlertCircle, Inbox, Loader2, RefreshCw } from 'lucide-react';
import { Button } from './Button';

export const LoadingState: React.FC<{
  message?: string;
  rows?: number;
}> = ({ message = 'Đang tải dữ liệu...', rows = 0 }) => {
  if (rows > 0) {
    return (
      <div className="space-y-3">
        {Array.from({ length: rows }).map((_, idx) => (
          <div
            key={idx}
            className="h-20 rounded-2xl border border-line bg-container animate-pulse"
          />
        ))}
      </div>
    );
  }

  return (
    <div className="rounded-3xl border border-line bg-container p-12 text-center space-y-3">
      <Loader2 className="w-7 h-7 animate-spin text-accent-strong mx-auto" />
      <p className="m-0 text-caption text-fg-muted font-medium">{message}</p>
    </div>
  );
};

export const EmptyState: React.FC<{
  icon?: React.ReactNode;
  title: string;
  description?: string;
  action?: React.ReactNode;
}> = ({ icon, title, description, action }) => (
  <div className="rounded-3xl border border-line bg-container p-10 sm:p-12 text-center max-w-xl mx-auto space-y-3 shadow-sm">
    <div className="w-14 h-14 mx-auto rounded-2xl bg-muted border border-line flex items-center justify-center text-fg-subtle">
      {icon || <Inbox className="w-6 h-6" />}
    </div>
    <h3 className="m-0 text-section font-bold text-fg">{title}</h3>
    {description && (
      <p className="m-0 text-caption text-fg-muted leading-relaxed">
        {description}
      </p>
    )}
    {action && <div className="pt-2 flex justify-center">{action}</div>}
  </div>
);

export const ErrorState: React.FC<{
  title?: string;
  message: string;
  onRetry?: () => void;
}> = ({
  title = 'Không thể tải dữ liệu',
  message,
  onRetry,
}) => (
  <div className="rounded-3xl border border-danger/30 bg-container p-8 sm:p-10 text-center max-w-lg mx-auto space-y-3">
    <div className="w-12 h-12 mx-auto rounded-2xl bg-danger-tint text-danger flex items-center justify-center">
      <AlertCircle className="w-5 h-5" />
    </div>
    <h3 className="m-0 text-section font-bold text-fg">{title}</h3>
    <p className="m-0 text-caption text-fg-muted">{message}</p>
    {onRetry && (
      <div className="pt-1">
        <Button
          variant="primary"
          size="md"
          onClick={onRetry}
          leftIcon={<RefreshCw className="w-4 h-4" />}
        >
          Thử lại
        </Button>
      </div>
    )}
  </div>
);
