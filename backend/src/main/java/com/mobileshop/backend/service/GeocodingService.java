package com.mobileshop.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mobileshop.backend.entity.GeocodingCache;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.GeocodingCacheRepository;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

/**
 * CN 44: Dịch vụ Reverse & Forward Geocoding tích hợp bộ nhớ đệm PostgreSQL (bảng geocoding_cache).
 * Giảm thiểu chi phí gọi Google Maps API thông qua cơ chế băm SHA-256 và tái sử dụng tọa độ đã tra cứu.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GeocodingService {

    private final GeocodingCacheRepository geocodingCacheRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Value("${google.maps.api-key:}")
    private String googleMapsApiKey;

    @Value("${geocoding.cache-ttl-days:30}")
    private int cacheTtlDays;

    @Data
    @Builder
    public static class GeocodingResultDto {
        private String queryHash;
        private String formattedAddress;
        private String province;
        private String district;
        private String ward;
        private Double latitude;
        private Double longitude;
        private String provider;
        private Integer hitCount;
        private Boolean fromCache;
    }

    @Transactional
    public GeocodingResultDto reverseGeocode(double lat, double lng) {
        validateCoordinates(lat, lng);

        // Chuẩn hóa làm tròn 4 chữ số thập phân (~11m) để tăng tỷ lệ trúng Cache (Cache Hit)
        double normLat = Math.round(lat * 10000.0) / 10000.0;
        double normLng = Math.round(lng * 10000.0) / 10000.0;
        String rawQuery = String.format(Locale.US, "REVERSE:%.4f,%.4f", normLat, normLng);
        String queryHash = sha256Hex(rawQuery);
        Instant now = Instant.now();

        Optional<GeocodingCache> cachedOpt = geocodingCacheRepository.findByQueryHash(queryHash);
        if (cachedOpt.isPresent() && cachedOpt.get().getExpiresAt().isAfter(now)) {
            GeocodingCache cached = cachedOpt.get();
            cached.setHitCount(cached.getHitCount() + 1);
            geocodingCacheRepository.save(cached);
            return toDto(cached, true);
        }

        ResolvedLocation resolved = resolveReverseExternalOrFallback(normLat, normLng);
        GeocodingCache saved = upsertCache(cachedOpt.orElse(null), queryHash, rawQuery, resolved, now);
        return toDto(saved, false);
    }

    @Transactional
    public GeocodingResultDto forwardGeocode(String address) {
        if (address == null || address.trim().length() < 3) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ADDRESS_QUERY",
                    "Địa chỉ cần định vị phải có tối thiểu 3 ký tự.");
        }
        String normalizedAddr = address.trim().replaceAll("\\s+", " ");
        String rawQuery = "FORWARD:" + normalizedAddr.toLowerCase(Locale.ROOT);
        String queryHash = sha256Hex(rawQuery);
        Instant now = Instant.now();

        Optional<GeocodingCache> cachedOpt = geocodingCacheRepository.findByQueryHash(queryHash);
        if (cachedOpt.isPresent() && cachedOpt.get().getExpiresAt().isAfter(now)) {
            GeocodingCache cached = cachedOpt.get();
            cached.setHitCount(cached.getHitCount() + 1);
            geocodingCacheRepository.save(cached);
            return toDto(cached, true);
        }

        ResolvedLocation resolved = resolveForwardExternalOrFallback(normalizedAddr);
        GeocodingCache saved = upsertCache(cachedOpt.orElse(null), queryHash, rawQuery, resolved, now);
        return toDto(saved, false);
    }

    public void validateCoordinates(double lat, double lng) {
        if (Double.isNaN(lat) || Double.isNaN(lng) || lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_COORDINATES",
                    "Tọa độ địa lý không hợp lệ (latitude thuộc [-90, 90], longitude thuộc [-180, 180]).");
        }
    }

    private GeocodingCache upsertCache(
            GeocodingCache existing,
            String queryHash,
            String rawQuery,
            ResolvedLocation resolved,
            Instant now
    ) {
        GeocodingCache entity = existing != null ? existing : new GeocodingCache();
        entity.setQueryHash(queryHash);
        entity.setRawQuery(rawQuery);
        entity.setFormattedAddress(resolved.formattedAddress);
        entity.setProvince(resolved.province);
        entity.setDistrict(resolved.district);
        entity.setWard(resolved.ward);
        entity.setLatitude(resolved.latitude);
        entity.setLongitude(resolved.longitude);
        entity.setProvider(resolved.provider);
        entity.setHitCount(existing != null ? existing.getHitCount() + 1 : 1);
        entity.setExpiresAt(now.plus(cacheTtlDays, ChronoUnit.DAYS));
        return geocodingCacheRepository.save(entity);
    }

    private GeocodingResultDto toDto(GeocodingCache c, boolean fromCache) {
        return GeocodingResultDto.builder()
                .queryHash(c.getQueryHash())
                .formattedAddress(c.getFormattedAddress())
                .province(c.getProvince())
                .district(c.getDistrict())
                .ward(c.getWard())
                .latitude(c.getLatitude())
                .longitude(c.getLongitude())
                .provider(c.getProvider())
                .hitCount(c.getHitCount())
                .fromCache(fromCache)
                .build();
    }

    private record ResolvedLocation(
            String formattedAddress,
            String province,
            String district,
            String ward,
            double latitude,
            double longitude,
            String provider
    ) {}

    private ResolvedLocation resolveReverseExternalOrFallback(double lat, double lng) {
        if (googleMapsApiKey != null && !googleMapsApiKey.isBlank()) {
            try {
                String url = String.format(Locale.US,
                        "https://maps.googleapis.com/maps/api/geocode/json?latlng=%.6f,%.6f&language=vi&key=%s",
                        lat, lng, URLEncoder.encode(googleMapsApiKey.trim(), StandardCharsets.UTF_8));
                HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofSeconds(5)).GET().build();
                HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                JsonNode root = objectMapper.readTree(res.body());
                if ("OK".equals(root.path("status").asText()) && root.path("results").size() > 0) {
                    JsonNode first = root.path("results").get(0);
                    return new ResolvedLocation(
                            first.path("formatted_address").asText(),
                            extractGoogleComponent(first, "administrative_area_level_1"),
                            extractGoogleComponent(first, "administrative_area_level_2"),
                            extractGoogleComponent(first, "sublocality_level_1"),
                            lat,
                            lng,
                            "GOOGLE_MAPS"
                    );
                }
            } catch (Exception e) {
                log.warn("[CN 44 Geocoding] Không gọi được Google Maps Reverse API: {}", e.getMessage());
            }
        }

        // Fallback nội bộ theo khu vực Việt Nam khi chưa cấu hình GOOGLE_MAPS_API_KEY
        if (Math.abs(lat - 10.7746) < 0.05 && Math.abs(lng - 106.7036) < 0.05) {
            return new ResolvedLocation(
                    String.format(Locale.US, "Khu vực Trung tâm Quận 1, TP. Hồ Chí Minh (%.4f, %.4f)", lat, lng),
                    "TP. Hồ Chí Minh", "Quận 1", "Phường Bến Nghé", lat, lng, "LOCAL_FALLBACK"
            );
        }
        if (lat >= 10.60 && lat <= 11.15 && lng >= 106.50 && lng <= 106.90) {
            String district = (lng > 106.73 && lat > 10.80) ? "TP. Thủ Đức" : "Quận 3";
            return new ResolvedLocation(
                    String.format(Locale.US, "%s, TP. Hồ Chí Minh (%.4f, %.4f)", district, lat, lng),
                    "TP. Hồ Chí Minh", district, "Trung tâm", lat, lng, "LOCAL_FALLBACK"
            );
        }
        if (lat >= 20.85 && lat <= 21.25 && lng >= 105.65 && lng <= 106.05) {
            return new ResolvedLocation(
                    String.format(Locale.US, "Quận Cầu Giấy, Hà Nội (%.4f, %.4f)", lat, lng),
                    "Hà Nội", "Quận Cầu Giấy", "Phường Dịch Vọng Hậu", lat, lng, "LOCAL_FALLBACK"
            );
        }
        return new ResolvedLocation(
                String.format(Locale.US, "Tọa độ định vị (%.4f, %.4f), Việt Nam", lat, lng),
                "TP. Hồ Chí Minh", "Trung tâm", "", lat, lng, "LOCAL_FALLBACK"
        );
    }

    private ResolvedLocation resolveForwardExternalOrFallback(String address) {
        if (googleMapsApiKey != null && !googleMapsApiKey.isBlank()) {
            try {
                String url = "https://maps.googleapis.com/maps/api/geocode/json?address="
                        + URLEncoder.encode(address, StandardCharsets.UTF_8)
                        + "&language=vi&key=" + URLEncoder.encode(googleMapsApiKey.trim(), StandardCharsets.UTF_8);
                HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofSeconds(5)).GET().build();
                HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                JsonNode root = objectMapper.readTree(res.body());
                if ("OK".equals(root.path("status").asText()) && root.path("results").size() > 0) {
                    JsonNode first = root.path("results").get(0);
                    JsonNode loc = first.path("geometry").path("location");
                    return new ResolvedLocation(
                            first.path("formatted_address").asText(address),
                            extractGoogleComponent(first, "administrative_area_level_1"),
                            extractGoogleComponent(first, "administrative_area_level_2"),
                            extractGoogleComponent(first, "sublocality_level_1"),
                            loc.path("lat").asDouble(10.774596),
                            loc.path("lng").asDouble(106.703556),
                            "GOOGLE_MAPS"
                    );
                }
            } catch (Exception e) {
                log.warn("[CN 44 Geocoding] Không gọi được Google Maps Forward API: {}", e.getMessage());
            }
        }

        String lower = address.toLowerCase(Locale.ROOT);
        if (lower.contains("hà nội") || lower.contains("ha noi") || lower.contains("cầu giấy") || lower.contains("cau giay") || lower.contains("đống đa") || lower.contains("hoàn kiếm")) {
            return new ResolvedLocation(address, "Hà Nội", "Quận Cầu Giấy", "Phường Dịch Vọng Hậu", 21.036812, 105.782451, "LOCAL_FALLBACK");
        }
        if (lower.contains("quận 3") || lower.contains("quan 3") || lower.contains("võ văn tần") || lower.contains("vo van tan") || lower.contains("quận 10")) {
            return new ResolvedLocation(address, "TP. Hồ Chí Minh", "Quận 3", "Phường 5", 10.771913, 106.687988, "LOCAL_FALLBACK");
        }
        if (lower.contains("thủ đức") || lower.contains("thu duc") || lower.contains("linh trung") || lower.contains("nông lâm")) {
            return new ResolvedLocation(address, "TP. Hồ Chí Minh", "TP. Thủ Đức", "Phường Linh Trung", 10.871200, 106.791800, "LOCAL_FALLBACK");
        }
        return new ResolvedLocation(address, "TP. Hồ Chí Minh", "Quận 1", "Phường Bến Nghé", 10.774596, 106.703556, "LOCAL_FALLBACK");
    }

    private String extractGoogleComponent(JsonNode resultNode, String targetType) {
        for (JsonNode comp : resultNode.path("address_components")) {
            for (JsonNode t : comp.path("types")) {
                if (targetType.equals(t.asText())) {
                    return comp.path("long_name").asText("");
                }
            }
        }
        return "";
    }

    private String sha256Hex(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 không khả dụng", e);
        }
    }
}
