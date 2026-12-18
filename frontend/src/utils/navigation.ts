import { RoleType } from '@/types/enums';

export function getDefaultHomeByRole(role?: RoleType | null): string {
  if (role === 'ADMIN') return '/admin/orders';
  if (role === 'STAFF') return '/staff/pos';
  return '/';
}

export function getRoleDisplayName(role?: RoleType | null): string {
  if (role === 'ADMIN') return 'Quản trị viên';
  if (role === 'STAFF') return 'Nhân viên';
  return 'Khách hàng';
}

/**
 * Xác định đường dẫn điều hướng sau đăng nhập:
 * Giữ lại trang người dùng đang muốn mở nếu thuộc đúng khu vực vai trò của họ;
 * ngược lại tự động chuyển về trang mặc định của khu vực tương ứng.
 */
export function resolvePostLoginRedirect(
  role?: RoleType | string | null,
  requestedFrom?: string | null
): string {
  const normalizedRole = (role as RoleType) || 'CUSTOMER';
  const cleanFrom = requestedFrom?.trim() || '';

  if (normalizedRole === 'ADMIN') {
    if (cleanFrom.startsWith('/admin')) return cleanFrom;
    return '/admin/orders';
  }

  if (normalizedRole === 'STAFF') {
    if (cleanFrom.startsWith('/staff')) return cleanFrom;
    return '/staff/pos';
  }

  if (
    cleanFrom.startsWith('/') &&
    !cleanFrom.startsWith('/admin') &&
    !cleanFrom.startsWith('/staff') &&
    !cleanFrom.startsWith('/login')
  ) {
    return cleanFrom;
  }

  return '/';
}
