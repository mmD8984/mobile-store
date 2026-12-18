package com.mobileshop.backend.security;

import com.mobileshop.backend.entity.Role;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.entity.UserStatus;
import com.mobileshop.backend.exception.AppException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * CN 03: Phân quyền RBAC cố định 3 Role (CUSTOMER, STAFF, ADMIN) & Khóa phạm vi cửa hàng (Store Scope).
 */
@Component
public class StoreScopeGuard {

    public User requireAuthenticated(User user) {
        if (user == null) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                    "Vui lòng đăng nhập để thực hiện thao tác này.");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AppException(HttpStatus.FORBIDDEN, "ACCOUNT_LOCKED",
                    "Tài khoản của bạn đã bị khóa hoặc ngừng hoạt động.");
        }
        return user;
    }

    public User requireAdmin(User user) {
        requireAuthenticated(user);
        if (user.getRole() != Role.ADMIN) {
            throw new AppException(HttpStatus.FORBIDDEN, "ADMIN_REQUIRED",
                    "Chức năng này chỉ dành cho Quản trị viên.");
        }
        return user;
    }

    public User requireStaffOrAdmin(User user) {
        requireAuthenticated(user);
        if (user.getRole() != Role.STAFF && user.getRole() != Role.ADMIN) {
            throw new AppException(HttpStatus.FORBIDDEN, "STAFF_OR_ADMIN_REQUIRED",
                    "Chức năng này chỉ dành cho Nhân viên cửa hàng hoặc Quản trị viên.");
        }
        if (user.getRole() == Role.STAFF && user.getStoreId() == null) {
            throw new AppException(HttpStatus.FORBIDDEN, "MISSING_STORE_ASSIGNMENT",
                    "Tài khoản nhân viên chưa được phân công chi nhánh làm việc.");
        }
        return user;
    }

    /**
     * Trả về storeId hiệu lực cho truy vấn lọc danh sách:
     * - Với STAFF: Bắt buộc khóa cứng vào user.storeId; nếu truyền requestedStoreId khác sẽ ném 403 Forbidden.
     * - Với ADMIN: Cho phép xem toàn chuỗi (null) hoặc lọc theo requestedStoreId bất kỳ.
     */
    public Long resolveEffectiveStoreId(User user, Long requestedStoreId) {
        requireStaffOrAdmin(user);
        if (user.getRole() == Role.STAFF) {
            Long assignedStoreId = user.getStoreId();
            if (requestedStoreId != null && !requestedStoreId.equals(assignedStoreId)) {
                throw new AppException(HttpStatus.FORBIDDEN, "STORE_SCOPE_VIOLATION",
                        "Nhân viên chỉ được phép xem và thao tác dữ liệu tại chi nhánh được phân công.");
            }
            return assignedStoreId;
        }
        return requestedStoreId;
    }

    /**
     * Bắt buộc xác định đúng 1 storeId cụ thể khi tạo phiếu nhập kho, kiểm kê hoặc bán tại quầy POS.
     */
    public Long requireTargetStoreId(User user, Long requestedStoreId) {
        Long effective = resolveEffectiveStoreId(user, requestedStoreId);
        if (effective == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "STORE_ID_REQUIRED",
                    "Vui lòng chọn chi nhánh thực hiện thao tác.");
        }
        return effective;
    }

    /**
     * Kiểm tra quyền thao tác trên một bản ghi thuộc về targetStoreId (VD: Đơn hàng, Phiếu nhập kho).
     */
    public void assertCanAccessStore(User user, Long targetStoreId) {
        requireStaffOrAdmin(user);
        if (user.getRole() == Role.STAFF && !user.getStoreId().equals(targetStoreId)) {
            throw new AppException(HttpStatus.FORBIDDEN, "STORE_SCOPE_VIOLATION",
                    "Bạn không có quyền truy cập dữ liệu của chi nhánh khác.");
        }
    }
}
