package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.SystemConfig;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.SystemConfigRepository;
import com.mobileshop.backend.security.StoreScopeGuard;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Quản lý Bảng Tham số Vận hành Hệ thống (system_configs - Bảng 4.3 Đặc tả v3).
 */
@Service
@RequiredArgsConstructor
public class SystemConfigService {

    private final SystemConfigRepository systemConfigRepository;
    private final StoreScopeGuard storeScopeGuard;

    @Data
    public static class UpdateConfigRequest {
        @NotBlank(message = "Giá trị cấu hình không được để trống")
        private String configValue;
        private String description;
    }

    @Transactional(readOnly = true)
    public List<SystemConfig> getAllConfigs(User admin) {
        storeScopeGuard.requireAdmin(admin);
        return systemConfigRepository.findAllByOrderByConfigKeyAsc();
    }

    @Transactional
    public SystemConfig updateConfig(User admin, String configKey, UpdateConfigRequest req) {
        storeScopeGuard.requireAdmin(admin);
        SystemConfig cfg = systemConfigRepository.findById(configKey)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy tham số cấu hình: " + configKey));

        String raw = req.getConfigValue().trim();
        validateByDataType(configKey, cfg.getDataType(), raw);

        cfg.setConfigValue(raw);
        if (req.getDescription() != null && !req.getDescription().isBlank()) {
            cfg.setDescription(req.getDescription().trim());
        }
        cfg.setUpdatedByAdminId(admin.getId());
        return systemConfigRepository.save(cfg);
    }

    @Transactional(readOnly = true)
    public int getInt(String key, int defaultValue) {
        return systemConfigRepository.findById(key)
                .map(c -> {
                    try {
                        return Integer.parseInt(c.getConfigValue().trim());
                    } catch (NumberFormatException e) {
                        return defaultValue;
                    }
                })
                .orElse(defaultValue);
    }

    @Transactional(readOnly = true)
    public BigDecimal getDecimal(String key, BigDecimal defaultValue) {
        return systemConfigRepository.findById(key)
                .map(c -> {
                    try {
                        return new BigDecimal(c.getConfigValue().trim());
                    } catch (NumberFormatException e) {
                        return defaultValue;
                    }
                })
                .orElse(defaultValue);
    }

    @Transactional(readOnly = true)
    public boolean getBoolean(String key, boolean defaultValue) {
        return systemConfigRepository.findById(key)
                .map(c -> Boolean.parseBoolean(c.getConfigValue().trim()))
                .orElse(defaultValue);
    }

    private void validateByDataType(String key, String dataType, String value) {
        if ("INTEGER".equalsIgnoreCase(dataType)) {
            try {
                int parsed = Integer.parseInt(value);
                if (parsed < 0) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_CONFIG_VALUE",
                            "Tham số '" + key + "' không được mang giá trị âm.");
                }
            } catch (NumberFormatException e) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_CONFIG_VALUE",
                        "Tham số '" + key + "' phải là số nguyên hợp lệ.");
            }
        } else if ("DECIMAL".equalsIgnoreCase(dataType)) {
            try {
                BigDecimal parsed = new BigDecimal(value);
                if (parsed.compareTo(BigDecimal.ZERO) < 0) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_CONFIG_VALUE",
                            "Tham số '" + key + "' không được nhỏ hơn 0.");
                }
            } catch (NumberFormatException e) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_CONFIG_VALUE",
                        "Tham số '" + key + "' phải là số thập phân hợp lệ.");
            }
        } else if ("BOOLEAN".equalsIgnoreCase(dataType)) {
            if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_CONFIG_VALUE",
                        "Tham số '" + key + "' chỉ chấp nhận true hoặc false.");
            }
        }
    }
}
