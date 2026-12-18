import React from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { ShieldAlert, ArrowRight, LogOut } from 'lucide-react';
import { RoleType } from '@/types/enums';
import { useAuthStore } from '@/store/useAuthStore';
import { getDefaultHomeByRole, getRoleDisplayName } from '@/utils/navigation';
import { Button } from '@/components/ui/Button';
import { LoadingState } from '@/components/ui/StateViews';

interface ProtectedRouteProps {
  allowedRoles?: RoleType[];
  children: React.ReactNode;
}

export const ProtectedRoute: React.FC<ProtectedRouteProps> = ({
  allowedRoles,
  children,
}) => {
  const { user, accessToken, isLoading, logout } = useAuthStore();
  const location = useLocation();
  const navigate = useNavigate();

  if (isLoading) {
    return (
      <div className="min-h-[60vh] flex items-center justify-center p-6 bg-layout">
        <LoadingState message="Đang kiểm tra phiên đăng nhập..." />
      </div>
    );
  }

  if (!user || !accessToken) {
    return (
      <Navigate
        to="/login"
        state={{ from: `${location.pathname}${location.search}` }}
        replace
      />
    );
  }

  if (allowedRoles && !allowedRoles.includes(user.role)) {
    const targetHome = getDefaultHomeByRole(user.role);
    return (
      <div className="min-h-screen bg-layout flex items-center justify-center p-6">
        <div className="max-w-md w-full rounded-3xl border border-line bg-container p-8 text-center space-y-4 shadow-pop">
          <div className="w-14 h-14 mx-auto rounded-2xl bg-danger-tint text-danger flex items-center justify-center">
            <ShieldAlert className="w-6 h-6" />
          </div>
          <h1 className="m-0 text-title font-bold text-fg">
            Không có quyền truy cập
          </h1>
          <p className="m-0 text-caption text-fg-muted leading-relaxed">
            Tài khoản của bạn đang đăng nhập với vai trò{' '}
            <strong className="text-fg">{getRoleDisplayName(user.role)}</strong>{' '}
            nên không thể mở trang này.
          </p>
          <div className="pt-2 flex flex-col sm:flex-row items-center justify-center gap-2.5">
            <Button
              variant="primary"
              onClick={() => navigate(targetHome, { replace: true })}
              rightIcon={<ArrowRight className="w-4 h-4" />}
            >
              Về trang của bạn
            </Button>
            <Button
              variant="outline"
              leftIcon={<LogOut className="w-4 h-4" />}
              onClick={async () => {
                await logout();
                navigate('/login', { replace: true });
              }}
            >
              Đổi tài khoản
            </Button>
          </div>
        </div>
      </div>
    );
  }

  return <>{children}</>;
};
