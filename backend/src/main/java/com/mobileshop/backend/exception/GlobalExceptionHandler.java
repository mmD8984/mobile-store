package com.mobileshop.backend.exception;

import com.mobileshop.backend.dto.response.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * CN 04: Validation & Xử lý Lỗi API Tập trung (@RestControllerAdvice).
 * Đảm bảo mã HTTP chuẩn xác (400, 401, 403, 404, 409, 429, 500) và tuyệt đối không lộ stack trace,
 * khóa bí mật hoặc chi tiết SQL nhạy cảm ra phía Client.
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getAllErrors().forEach(error -> {
            String fieldName = error instanceof FieldError fe ? fe.getField() : error.getObjectName();
            String errorMessage = error.getDefaultMessage();
            errors.putIfAbsent(fieldName, errorMessage);
        });

        String firstMsg = errors.values().stream().findFirst().orElse("Dữ liệu đầu vào không hợp lệ");
        ApiResponse<Map<String, String>> response = ApiResponse.<Map<String, String>>builder()
                .status(HttpStatus.BAD_REQUEST.value())
                .code("VALIDATION_ERROR")
                .message(firstMsg)
                .fieldErrors(errors)
                .data(errors)
                .build();

        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> handleConstraintViolation(ConstraintViolationException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getConstraintViolations().forEach(cv -> {
            String path = cv.getPropertyPath() != null ? cv.getPropertyPath().toString() : "param";
            errors.putIfAbsent(path, cv.getMessage());
        });

        String firstMsg = errors.values().stream().findFirst().orElse("Tham số truy vấn không hợp lệ.");
        return ResponseEntity.badRequest().body(ApiResponse.<Map<String, String>>builder()
                .status(HttpStatus.BAD_REQUEST.value())
                .code("CONSTRAINT_VIOLATION")
                .message(firstMsg)
                .fieldErrors(errors)
                .data(errors)
                .build());
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class,
            IllegalArgumentException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleBadRequestFormat(Exception ex) {
        log.warn("[API 400] Định dạng yêu cầu không hợp lệ: {}", ex.getMessage());
        return ResponseEntity.badRequest().body(ApiResponse.<Void>builder()
                .status(HttpStatus.BAD_REQUEST.value())
                .code("BAD_REQUEST")
                .message("Định dạng dữ liệu gửi lên không hợp lệ. Vui lòng kiểm tra lại thông tin đầu vào.")
                .build());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.<Void>builder()
                .status(HttpStatus.BAD_REQUEST.value())
                .code("FILE_TOO_LARGE")
                .message("Tệp tải lên vượt quá dung lượng tối đa cho phép (10MB).")
                .build());
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthenticationException(AuthenticationException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.<Void>builder()
                .status(HttpStatus.UNAUTHORIZED.value())
                .code("UNAUTHORIZED")
                .message("Vui lòng đăng nhập hoặc cung cấp phiên xác thực hợp lệ.")
                .build());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDeniedException(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.<Void>builder()
                .status(HttpStatus.FORBIDDEN.value())
                .code("FORBIDDEN")
                .message("Bạn không có quyền thực hiện thao tác này hoặc vượt ngoài phạm vi chi nhánh được phân công.")
                .build());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResourceFound(NoResourceFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.<Void>builder()
                .status(HttpStatus.NOT_FOUND.value())
                .code("NOT_FOUND")
                .message("Không tìm thấy đường dẫn tài nguyên yêu cầu.")
                .build());
    }

    @ExceptionHandler({
            PessimisticLockingFailureException.class,
            OptimisticLockingFailureException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleConcurrencyConflict(Exception ex) {
        log.warn("[API 409] Xung đột khóa đồng thời tồn kho/đơn hàng: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.<Void>builder()
                .status(HttpStatus.CONFLICT.value())
                .code("CONCURRENCY_CONFLICT")
                .message("Dữ liệu tồn kho hoặc đơn hàng đang được xử lý đồng thời bởi giao dịch khác. Vui lòng thử lại.")
                .build());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        log.warn("[API 409] Vi phạm toàn vẹn dữ liệu CSDL: {}", ex.getMostSpecificCause().getMessage());
        String rawMsg = ex.getMostSpecificCause().getMessage() != null
                ? ex.getMostSpecificCause().getMessage().toLowerCase()
                : "";
        String safeMessage = "Dữ liệu bị trùng lặp hoặc vi phạm ràng buộc toàn vẹn (tồn kho / khóa ngoại).";
        if (rawMsg.contains("chk_store_inventory_non_negative")) {
            safeMessage = "Không đủ số lượng hàng sẵn có để thực hiện giao dịch.";
        } else if (rawMsg.contains("unique") || rawMsg.contains("duplicate")) {
            safeMessage = "Mã định danh, đường dẫn slug, mã SKU, mã IMEI hoặc thông tin đã tồn tại trong hệ thống.";
        } else if (rawMsg.contains("foreign key") || rawMsg.contains("restrict")) {
            safeMessage = "Không thể xóa bản ghi đang có dữ liệu sản phẩm, tồn kho hoặc đơn hàng liên kết.";
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.<Void>builder()
                .status(HttpStatus.CONFLICT.value())
                .code("DATA_INTEGRITY_CONFLICT")
                .message(safeMessage)
                .build());
    }

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiResponse<Void>> handleAppException(AppException ex) {
        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .status(ex.getStatus().value())
                .code(ex.getCode())
                .message(ex.getMessage())
                .build();
        return ResponseEntity.status(ex.getStatus()).body(response);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGeneralException(Exception ex) {
        log.error("[API 500] Lỗi nội bộ không mong muốn trên máy chủ:", ex);
        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .status(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .code("INTERNAL_SERVER_ERROR")
                .message("Đã xảy ra lỗi hệ thống nội bộ. Vui lòng thử lại sau.")
                .build();

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }
}
