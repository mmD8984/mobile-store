package com.mobileshop.backend.service;

import com.mobileshop.backend.dto.response.StoreResponse;
import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import jakarta.validation.constraints.*;
import lombok.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * CN 17: Quản lý Mạng lưới Cửa hàng / Chi nhánh (Kho Tổng is_main_store, tọa độ GPS, chặn đóng cửa khi còn đơn xử lý).
 * CN 18: Quản lý & Phân công Nhân viên Chi nhánh (STAFF/ADMIN theo SĐT hoặc Google, khóa store_id, điều chuyển & khóa phiên).
 */
@Service
@RequiredArgsConstructor
public class AdminStoreAndStaffService {

    private static final List<String> ACTIVE_ORDER_STATUSES = List.of(
            "PENDING", "CONFIRMED", "PREPARING", "READY_FOR_PICKUP", "SHIPPING", "DELIVERY_FAILED"
    );
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final StoreRepository storeRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final StaffBranchAssignmentRepository assignmentRepository;
    private final GeocodingService geocodingService;

    @Data
    public static class UpsertStoreRequest {
        @NotBlank(message = "Mã cửa hàng không được để trống")
        @Size(min = 2, max = 30)
        private String code;

        @NotBlank(message = "Tên cửa hàng không được để trống")
        @Size(min = 3, max = 150)
        private String name;

        @NotBlank(message = "Địa chỉ chi tiết không được để trống")
        @Size(max = 300)
        private String address;

        @NotBlank(message = "Tỉnh/Thành phố không được để trống")
        @Size(max = 100)
        private String province;

        @NotBlank(message = "Quận/Huyện không được để trống")
        @Size(max = 100)
        private String district;

        @Size(max = 100)
        private String ward;

        @NotBlank(message = "Số hotline không được để trống")
        @Size(max = 20)
        private String hotline;

        @Email(message = "Email cửa hàng không hợp lệ")
        @Size(max = 150)
        private String email;

        private String openTime = "08:00";
        private String closeTime = "21:30";

        @NotNull(message = "Vĩ độ (latitude) là bắt buộc")
        @DecimalMin(value = "-90.0", message = "Latitude tối thiểu -90")
        @DecimalMax(value = "90.0", message = "Latitude tối đa 90")
        private Double latitude;

        @NotNull(message = "Kinh độ (longitude) là bắt buộc")
        @DecimalMin(value = "-180.0", message = "Longitude tối thiểu -180")
        @DecimalMax(value = "180.0", message = "Longitude tối đa 180")
        private Double longitude;

        @Size(max = 500)
        private String imageUrl;

        private Boolean isMainStore = false;
        private Boolean canFulfillOnline = true;
        private Boolean canClickAndCollect = true;
        private Boolean isActive = true;
    }

    @Data
    public static class CreateStaffRequest {
        @NotBlank(message = "Họ và tên nhân sự không được để trống")
        @Size(min = 2, max = 150)
        private String fullName;

        @NotBlank(message = "Mã nhân viên không được để trống")
        @Size(min = 2, max = 30)
        private String employeeCode;

        @NotBlank(message = "Chức danh công việc không được để trống")
        @Size(min = 2, max = 100)
        private String jobTitle;

        @NotBlank(message = "Vai trò kỹ thuật là bắt buộc (STAFF | ADMIN)")
        private String role;

        @NotBlank(message = "Phương thức đăng nhập là bắt buộc (PHONE | GOOGLE)")
        private String loginMethod;

        private String phoneNumber;
        private String email;
        private Long storeId;
        private String assignmentReason;
    }

    @Data
    public static class UpdateStaffRequest {
        @NotBlank(message = "Họ và tên nhân sự không được để trống")
        @Size(min = 2, max = 150)
        private String fullName;

        @NotBlank(message = "Mã nhân viên không được để trống")
        @Size(min = 2, max = 30)
        private String employeeCode;

        @NotBlank(message = "Chức danh công việc không được để trống")
        @Size(min = 2, max = 100)
        private String jobTitle;
    }

    @Data
    public static class TransferStoreRequest {
        @NotNull(message = "Chi nhánh điều chuyển đến (toStoreId) là bắt buộc")
        private Long toStoreId;

        @NotBlank(message = "Lý do điều chuyển chi nhánh không được để trống")
        @Size(max = 255)
        private String reason;
    }

    @Data
    public static class UpdateStaffStatusRequest {
        @NotBlank(message = "Trạng thái tài khoản là bắt buộc (ACTIVE | LOCKED)")
        private String status;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StaffMemberDto {
        private Long id;
        private String fullName;
        private String employeeCode;
        private String jobTitle;
        private String role;
        private String loginMethod;
        private String phoneNumber;
        private String email;
        private Long storeId;
        private String storeCode;
        private String storeName;
        private String status;
        private Instant lastLoginAt;
        private Instant createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StaffAssignmentHistoryDto {
        private Long id;
        private Long staffUserId;
        private String staffName;
        private String employeeCode;
        private Long fromStoreId;
        private String fromStoreName;
        private Long toStoreId;
        private String toStoreName;
        private Long assignedByAdminId;
        private String assignedByAdminName;
        private String reason;
        private Instant assignedAt;
    }

    // =========================================================================
    // CN 17: QUẢN LÝ MẠNG LƯỚI CỬA HÀNG / CHI NHÁNH
    // =========================================================================

    @Transactional(readOnly = true)
    public List<StoreResponse> getAllStoresAdmin(String keyword) {
        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";
        return storeRepository.findAllByOrderByIsMainStoreDescIdAsc()
                .stream()
                .filter(s -> kw.isEmpty()
                        || s.getName().toLowerCase(Locale.ROOT).contains(kw)
                        || s.getCode().toLowerCase(Locale.ROOT).contains(kw)
                        || s.getAddress().toLowerCase(Locale.ROOT).contains(kw)
                        || s.getProvince().toLowerCase(Locale.ROOT).contains(kw))
                .map(this::toAdminStoreResponse)
                .toList();
    }

    @Transactional
    public StoreResponse createStore(UpsertStoreRequest req) {
        geocodingService.validateCoordinates(req.getLatitude(), req.getLongitude());
        String cleanCode = req.getCode().trim().toUpperCase(Locale.ROOT);
        if (storeRepository.existsByCodeIgnoreCase(cleanCode)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_STORE_CODE",
                    "Mã cửa hàng '" + cleanCode + "' đã tồn tại trên hệ thống.");
        }

        if (Boolean.TRUE.equals(req.getIsMainStore())) {
            clearExistingMainStore(null);
        }

        Store store = Store.builder()
                .code(cleanCode)
                .name(req.getName().trim())
                .address(req.getAddress().trim())
                .province(req.getProvince().trim())
                .district(req.getDistrict().trim())
                .ward(req.getWard() != null ? req.getWard().trim() : null)
                .hotline(req.getHotline().trim())
                .email(req.getEmail() != null && !req.getEmail().isBlank() ? req.getEmail().trim() : null)
                .openTime(parseTimeOrDefault(req.getOpenTime(), LocalTime.of(8, 0)))
                .closeTime(parseTimeOrDefault(req.getCloseTime(), LocalTime.of(21, 30)))
                .latitude(req.getLatitude())
                .longitude(req.getLongitude())
                .imageUrl(req.getImageUrl())
                .isMainStore(req.getIsMainStore() != null ? req.getIsMainStore() : false)
                .canFulfillOnline(req.getCanFulfillOnline() != null ? req.getCanFulfillOnline() : true)
                .canClickAndCollect(req.getCanClickAndCollect() != null ? req.getCanClickAndCollect() : true)
                .isActive(req.getIsActive() != null ? req.getIsActive() : true)
                .build();

        return toAdminStoreResponse(storeRepository.save(store));
    }

    @Transactional
    public StoreResponse updateStore(Long storeId, UpsertStoreRequest req) {
        geocodingService.validateCoordinates(req.getLatitude(), req.getLongitude());
        Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy cửa hàng #" + storeId));

        String cleanCode = req.getCode().trim().toUpperCase(Locale.ROOT);
        if (storeRepository.existsByCodeIgnoreCaseAndIdNot(cleanCode, storeId)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_STORE_CODE",
                    "Mã cửa hàng '" + cleanCode + "' đã được sử dụng bởi chi nhánh khác.");
        }

        // CN 17 Bước 6: Kiểm tra không còn đơn đang xử lý trước khi đóng cửa hàng
        if (Boolean.FALSE.equals(req.getIsActive()) && Boolean.TRUE.equals(store.getIsActive())) {
            assertNoActiveOrdersBeforeClosingStore(store);
        }

        if (Boolean.TRUE.equals(req.getIsMainStore())) {
            clearExistingMainStore(storeId);
        }

        store.setCode(cleanCode);
        store.setName(req.getName().trim());
        store.setAddress(req.getAddress().trim());
        store.setProvince(req.getProvince().trim());
        store.setDistrict(req.getDistrict().trim());
        store.setWard(req.getWard() != null ? req.getWard().trim() : null);
        store.setHotline(req.getHotline().trim());
        store.setEmail(req.getEmail() != null && !req.getEmail().isBlank() ? req.getEmail().trim() : null);
        store.setOpenTime(parseTimeOrDefault(req.getOpenTime(), store.getOpenTime()));
        store.setCloseTime(parseTimeOrDefault(req.getCloseTime(), store.getCloseTime()));
        store.setLatitude(req.getLatitude());
        store.setLongitude(req.getLongitude());
        store.setImageUrl(req.getImageUrl());
        if (req.getIsMainStore() != null) store.setIsMainStore(req.getIsMainStore());
        if (req.getCanFulfillOnline() != null) store.setCanFulfillOnline(req.getCanFulfillOnline());
        if (req.getCanClickAndCollect() != null) store.setCanClickAndCollect(req.getCanClickAndCollect());
        if (req.getIsActive() != null) store.setIsActive(req.getIsActive());

        return toAdminStoreResponse(storeRepository.save(store));
    }

    @Transactional
    public StoreResponse toggleStoreStatus(Long storeId, boolean isActive) {
        Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy cửa hàng #" + storeId));

        if (!isActive && Boolean.TRUE.equals(store.getIsActive())) {
            assertNoActiveOrdersBeforeClosingStore(store);
        }
        store.setIsActive(isActive);
        return toAdminStoreResponse(storeRepository.save(store));
    }

    private void assertNoActiveOrdersBeforeClosingStore(Store store) {
        long activeOrders = orderRepository.countByStoreIdAndOrderStatusIn(store.getId(), ACTIVE_ORDER_STATUSES);
        if (activeOrders > 0) {
            throw new AppException(HttpStatus.CONFLICT, "STORE_HAS_ACTIVE_ORDERS",
                    "Không thể tạm đóng cửa '" + store.getName() + "' vì đang còn " + activeOrders
                            + " đơn hàng chưa hoàn tất xử lý.");
        }
    }

    private void clearExistingMainStore(Long excludeId) {
        List<Store> all = storeRepository.findAll();
        for (Store s : all) {
            if (Boolean.TRUE.equals(s.getIsMainStore()) && (excludeId == null || !excludeId.equals(s.getId()))) {
                s.setIsMainStore(false);
                storeRepository.save(s);
            }
        }
    }

    // =========================================================================
    // CN 18: QUẢN LÝ & PHÂN CÔNG NHÂN SỰ CHI NHÁNH (STORE_ID)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<StaffMemberDto> getAllStaffAndAdmins(Long storeId, String role, String status, String keyword) {
        List<User> staffList = userRepository.findByRoleInOrderByIdAsc(List.of(Role.STAFF, Role.ADMIN));
        Map<Long, Store> storesById = storeRepository.findAll().stream()
                .collect(Collectors.toMap(Store::getId, s -> s));

        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";
        String rFilter = role != null ? role.trim().toUpperCase(Locale.ROOT) : "";
        String sFilter = status != null ? status.trim().toUpperCase(Locale.ROOT) : "";

        return staffList.stream()
                .filter(u -> {
                    if (storeId != null && !storeId.equals(u.getStoreId())) return false;
                    if (!rFilter.isEmpty() && !"ALL".equals(rFilter) && !u.getRole().name().equals(rFilter)) return false;
                    if (!sFilter.isEmpty() && !"ALL".equals(sFilter) && !u.getStatus().name().equals(sFilter)) return false;
                    if (!kw.isEmpty()) {
                        boolean mName = u.getFullName().toLowerCase(Locale.ROOT).contains(kw);
                        boolean mEmp = u.getEmployeeCode() != null && u.getEmployeeCode().toLowerCase(Locale.ROOT).contains(kw);
                        boolean mPhone = u.getPhoneNumber() != null && u.getPhoneNumber().contains(kw);
                        boolean mEmail = u.getEmail() != null && u.getEmail().toLowerCase(Locale.ROOT).contains(kw);
                        boolean mJob = u.getJobTitle() != null && u.getJobTitle().toLowerCase(Locale.ROOT).contains(kw);
                        return mName || mEmp || mPhone || mEmail || mJob;
                    }
                    return true;
                })
                .map(u -> toStaffDto(u, storesById))
                .toList();
    }

    @Transactional
    public StaffMemberDto createStaffOrAdmin(User currentAdmin, CreateStaffRequest req) {
        Role targetRole;
        try {
            targetRole = Role.valueOf(req.getRole().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Role chỉ chấp nhận STAFF hoặc ADMIN.");
        }
        if (targetRole == Role.CUSTOMER) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ROLE",
                    "Chức năng quản lý nhân sự chỉ cấp tài khoản Nhân viên hoặc Quản trị viên.");
        }

        String empCode = req.getEmployeeCode().trim().toUpperCase(Locale.ROOT);
        if (userRepository.existsByEmployeeCode(empCode)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_EMPLOYEE_CODE",
                    "Mã nhân viên '" + empCode + "' đã tồn tại.");
        }

        String method = req.getLoginMethod().trim().toUpperCase(Locale.ROOT);
        String phone = null;
        String email = null;

        if ("PHONE".equals(method)) {
            phone = req.getPhoneNumber() != null ? req.getPhoneNumber().trim() : "";
            if (!phone.matches("^0[0-9]{9}$")) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_PHONE",
                        "Phương thức đăng nhập SĐT yêu cầu khai báo Số điện thoại hợp lệ (10 chữ số bắt đầu bằng 0).");
            }
            if (userRepository.existsByPhoneNumber(phone)) {
                throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_PHONE",
                        "Số điện thoại '" + phone + "' đã được đăng ký bởi tài khoản khác.");
            }
        } else if ("GOOGLE".equals(method)) {
            email = req.getEmail() != null ? req.getEmail().trim().toLowerCase(Locale.ROOT) : "";
            if (email.isEmpty() || !email.matches("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL",
                        "Phương thức đăng nhập Google yêu cầu khai báo địa chỉ Email hợp lệ.");
            }
            if (userRepository.existsByEmailIgnoreCase(email)) {
                throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_EMAIL",
                        "Email '" + email + "' đã được đăng ký bởi tài khoản khác.");
            }
        } else {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_LOGIN_METHOD",
                    "Phương thức đăng nhập nhân sự chỉ chấp nhận Số điện thoại hoặc Google.");
        }

        Long assignedStoreId = null;
        Store assignedStore = null;
        if (targetRole == Role.STAFF) {
            if (req.getStoreId() == null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "STAFF_STORE_REQUIRED",
                        "Tài khoản Nhân viên bắt buộc phải được phân công chi nhánh làm việc.");
            }
            assignedStore = storeRepository.findById(req.getStoreId())
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy chi nhánh phân công."));
            assignedStoreId = assignedStore.getId();
        }

        User created = userRepository.save(User.builder()
                .phoneNumber(phone)
                .isPhoneVerified(phone != null)
                .email(email)
                .isEmailVerified(false)
                .googleSub(null)
                .fullName(req.getFullName().trim())
                .role(targetRole)
                .employeeCode(empCode)
                .jobTitle(req.getJobTitle().trim())
                .storeId(assignedStoreId)
                .status(UserStatus.ACTIVE)
                .tokenVersion(1)
                .build());

        if (targetRole == Role.STAFF && assignedStoreId != null) {
            assignmentRepository.save(StaffBranchAssignment.builder()
                    .staffUserId(created.getId())
                    .fromStoreId(null)
                    .toStoreId(assignedStoreId)
                    .assignedByAdminId(currentAdmin.getId())
                    .reason(req.getAssignmentReason() != null && !req.getAssignmentReason().isBlank()
                            ? req.getAssignmentReason().trim()
                            : "Phân công chi nhánh khi tiếp nhận nhân sự mới")
                    .build());
        }

        Map<Long, Store> storesMap = assignedStore != null ? Map.of(assignedStore.getId(), assignedStore) : Map.of();
        return toStaffDto(created, storesMap);
    }

    @Transactional
    public StaffMemberDto updateStaffInfo(Long staffId, UpdateStaffRequest req) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản nhân sự #" + staffId));
        if (staff.getRole() == Role.CUSTOMER) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Tài khoản này là Khách hàng, không phải Nhân sự.");
        }

        String empCode = req.getEmployeeCode().trim().toUpperCase(Locale.ROOT);
        if (userRepository.existsByEmployeeCodeAndIdNot(empCode, staffId)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_EMPLOYEE_CODE",
                    "Mã nhân viên '" + empCode + "' đã tồn tại.");
        }

        staff.setFullName(req.getFullName().trim());
        staff.setEmployeeCode(empCode);
        staff.setJobTitle(req.getJobTitle().trim());
        User saved = userRepository.save(staff);

        Map<Long, Store> storesById = storeRepository.findAll().stream().collect(Collectors.toMap(Store::getId, s -> s));
        return toStaffDto(saved, storesById);
    }

    @Transactional
    public StaffMemberDto transferStaffBranch(User currentAdmin, Long staffId, TransferStoreRequest req) {
        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy nhân viên #" + staffId));
        if (staff.getRole() != Role.STAFF) {
            throw new AppException(HttpStatus.BAD_REQUEST, "ONLY_STAFF_TRANSFERABLE",
                    "Chỉ tài khoản Role STAFF mới áp dụng điều chuyển chi nhánh (Role ADMIN quản trị toàn chuỗi).");
        }

        Store toStore = storeRepository.findById(req.getToStoreId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy chi nhánh đích."));

        Long fromStoreId = staff.getStoreId();
        if (toStore.getId().equals(fromStoreId)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "SAME_STORE_TRANSFER",
                    "Nhân viên hiện đã thuộc chi nhánh '" + toStore.getName() + "'.");
        }

        staff.setStoreId(toStore.getId());
        // Tăng tokenVersion để bắt buộc làm mới JWT chứa storeId mới
        staff.setTokenVersion(staff.getTokenVersion() + 1);
        User saved = userRepository.save(staff);

        assignmentRepository.save(StaffBranchAssignment.builder()
                .staffUserId(saved.getId())
                .fromStoreId(fromStoreId)
                .toStoreId(toStore.getId())
                .assignedByAdminId(currentAdmin.getId())
                .reason(req.getReason().trim())
                .build());

        Map<Long, Store> storesById = storeRepository.findAll().stream().collect(Collectors.toMap(Store::getId, s -> s));
        return toStaffDto(saved, storesById);
    }

    @Transactional
    public StaffMemberDto updateStaffStatus(User currentAdmin, Long staffId, UpdateStaffStatusRequest req) {
        if (currentAdmin.getId().equals(staffId)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "CANNOT_LOCK_SELF",
                    "Bạn không thể tự khóa tài khoản Quản trị viên đang đăng nhập của chính mình.");
        }

        User staff = userRepository.findById(staffId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản nhân sự #" + staffId));
        if (staff.getRole() == Role.CUSTOMER) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Tài khoản này không thuộc phân hệ nhân sự.");
        }

        UserStatus nextStatus;
        try {
            nextStatus = UserStatus.valueOf(req.getStatus().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Trạng thái không hợp lệ (ACTIVE | LOCKED).");
        }

        staff.setStatus(nextStatus);
        // CN 18 Bước 6: Khóa tài khoản nhân viên nghỉ việc và hủy ngay phiên làm việc JWT hiện tại!
        if (nextStatus != UserStatus.ACTIVE) {
            staff.setTokenVersion(staff.getTokenVersion() + 1);
        }
        User saved = userRepository.save(staff);

        Map<Long, Store> storesById = storeRepository.findAll().stream().collect(Collectors.toMap(Store::getId, s -> s));
        return toStaffDto(saved, storesById);
    }

    @Transactional(readOnly = true)
    public List<StaffAssignmentHistoryDto> getAssignmentHistory(Long staffUserId) {
        List<StaffBranchAssignment> list = staffUserId != null
                ? assignmentRepository.findByStaffUserIdOrderByAssignedAtDesc(staffUserId)
                : assignmentRepository.findAllByOrderByAssignedAtDesc();

        Map<Long, User> usersById = userRepository.findAll().stream().collect(Collectors.toMap(User::getId, u -> u));
        Map<Long, Store> storesById = storeRepository.findAll().stream().collect(Collectors.toMap(Store::getId, s -> s));

        return list.stream().map(a -> {
            User staff = usersById.get(a.getStaffUserId());
            User admin = usersById.get(a.getAssignedByAdminId());
            Store fromStore = a.getFromStoreId() != null ? storesById.get(a.getFromStoreId()) : null;
            Store toStore = storesById.get(a.getToStoreId());
            return StaffAssignmentHistoryDto.builder()
                    .id(a.getId())
                    .staffUserId(a.getStaffUserId())
                    .staffName(staff != null ? staff.getFullName() : "N/A")
                    .employeeCode(staff != null ? staff.getEmployeeCode() : null)
                    .fromStoreId(a.getFromStoreId())
                    .fromStoreName(fromStore != null ? fromStore.getName() : "Tiếp nhận mới")
                    .toStoreId(a.getToStoreId())
                    .toStoreName(toStore != null ? toStore.getName() : ("Store #" + a.getToStoreId()))
                    .assignedByAdminId(a.getAssignedByAdminId())
                    .assignedByAdminName(admin != null ? admin.getFullName() : "Admin")
                    .reason(a.getReason())
                    .assignedAt(a.getAssignedAt())
                    .build();
        }).toList();
    }

    private StoreResponse toAdminStoreResponse(Store s) {
        long activeOrders = orderRepository.countByStoreIdAndOrderStatusIn(s.getId(), ACTIVE_ORDER_STATUSES);
        return StoreResponse.builder()
                .id(s.getId())
                .code(s.getCode())
                .name(s.getName())
                .address(s.getAddress())
                .province(s.getProvince())
                .district(s.getDistrict())
                .ward(s.getWard())
                .hotline(s.getHotline())
                .email(s.getEmail())
                .openTime(s.getOpenTime() != null ? s.getOpenTime().format(TIME_FMT) : "08:00")
                .closeTime(s.getCloseTime() != null ? s.getCloseTime().format(TIME_FMT) : "21:30")
                .latitude(s.getLatitude())
                .longitude(s.getLongitude())
                .imageUrl(s.getImageUrl())
                .isMainStore(s.getIsMainStore())
                .canFulfillOnline(s.getCanFulfillOnline())
                .canClickAndCollect(s.getCanClickAndCollect())
                .isActive(s.getIsActive())
                .activeOrdersCount(activeOrders)
                .build();
    }

    private StaffMemberDto toStaffDto(User u, Map<Long, Store> storesById) {
        Store st = u.getStoreId() != null ? storesById.get(u.getStoreId()) : null;
        String method = (u.getPhoneNumber() != null && !u.getPhoneNumber().isBlank()) ? "PHONE" : "GOOGLE";
        return StaffMemberDto.builder()
                .id(u.getId())
                .fullName(u.getFullName())
                .employeeCode(u.getEmployeeCode())
                .jobTitle(u.getJobTitle())
                .role(u.getRole().name())
                .loginMethod(method)
                .phoneNumber(u.getPhoneNumber())
                .email(u.getEmail())
                .storeId(u.getStoreId())
                .storeCode(st != null ? st.getCode() : null)
                .storeName(st != null ? st.getName() : null)
                .status(u.getStatus().name())
                .lastLoginAt(u.getLastLoginAt())
                .createdAt(u.getCreatedAt())
                .build();
    }

    private LocalTime parseTimeOrDefault(String raw, LocalTime fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            String trimmed = raw.trim();
            return trimmed.length() == 5 ? LocalTime.parse(trimmed, TIME_FMT) : LocalTime.parse(trimmed);
        } catch (Exception e) {
            return fallback;
        }
    }
}
