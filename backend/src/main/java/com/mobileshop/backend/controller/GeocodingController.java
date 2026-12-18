package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.service.GeocodingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/geocoding")
@RequiredArgsConstructor
@Tag(
    name = "CN 44 - Cache Tọa độ Geocoding & Reverse Geocoding",
    description = "Chuyển đổi hai chiều Địa chỉ <-> Tọa độ GPS có lưu bộ nhớ đệm PostgreSQL (geocoding_cache)"
)
public class GeocodingController {

    private final GeocodingService geocodingService;

    @GetMapping("/reverse")
    @Operation(summary = "1. Reverse Geocoding từ tọa độ GPS sang địa chỉ (ưu tiên đọc từ geocoding_cache)")
    public ResponseEntity<ApiResponse<GeocodingService.GeocodingResultDto>> reverseGeocode(
            @RequestParam double lat,
            @RequestParam double lng
    ) {
        GeocodingService.GeocodingResultDto result = geocodingService.reverseGeocode(lat, lng);
        return ResponseEntity.ok(ApiResponse.<GeocodingService.GeocodingResultDto>builder()
                .status(200)
                .message("Xác định địa chỉ từ vị trí thành công.")
                .data(result)
                .build());
    }

    @GetMapping("/forward")
    @Operation(summary = "2. Forward Geocoding từ địa chỉ văn bản sang tọa độ GPS (ưu tiên đọc từ geocoding_cache)")
    public ResponseEntity<ApiResponse<GeocodingService.GeocodingResultDto>> forwardGeocode(
            @RequestParam String address
    ) {
        GeocodingService.GeocodingResultDto result = geocodingService.forwardGeocode(address);
        return ResponseEntity.ok(ApiResponse.<GeocodingService.GeocodingResultDto>builder()
                .status(200)
                .message("Xác định vị trí từ địa chỉ thành công.")
                .data(result)
                .build());
    }
}
