package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import com.mobileshop.backend.util.ImeiValidator;
import jakarta.validation.constraints.*;
import lombok.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * CN 20: Bảng Tồn kho Chi tiết 2 Lớp theo Store & SKU + Sổ cái Nhật ký Biến động Tồn kho (khóa phạm vi store_id cho STAFF).
 * CN 37: Quản lý Nhập kho, Kiểm kê & Khai báo Lô N IMEI Đầu vào (súng quét barcode + tải file Excel .xlsx/.csv, Luhn 15 số).
 */
@Service
@RequiredArgsConstructor
public class InventoryAndReceiptService {

    private static final DateTimeFormatter CODE_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final StoreInventoryRepository storeInventoryRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final StoreRepository storeRepository;
    private final ProductSkuRepository productSkuRepository;
    private final ProductSerialRepository productSerialRepository;
    private final SupplierRepository supplierRepository;
    private final GoodsReceiptRepository goodsReceiptRepository;
    private final GoodsReceiptItemRepository goodsReceiptItemRepository;
    private final UserRepository userRepository;
    private final StoreScopeGuard storeScopeGuard;

    // =========================================================================
    // DTOs CHO CN 20 & CN 37
    // =========================================================================

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DetailedInventoryRowDto {
        private Long id;
        private Long storeId;
        private String storeCode;
        private String storeName;
        private Long skuId;
        private String skuCode;
        private String barcode;
        private String productName;
        private String skuName;
        private String categoryName;
        private String categorySlug;
        private String brandName;
        private String productType;
        private Boolean requiresSerial;
        private Integer quantity;
        private Integer reservedQuantity;
        private Integer transferHoldQuantity;
        private Integer availableQuantity;
        private Integer lowStockThreshold;
        private String stockAlertLevel; // IN_STOCK | LOW_STOCK | OUT_OF_STOCK
        private Instant updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class InventoryTransactionDto {
        private Long id;
        private Long storeId;
        private String storeCode;
        private String storeName;
        private Long skuId;
        private String skuCode;
        private String productName;
        private String skuName;
        private String transactionType;
        private Integer quantityChange;
        private Integer reservedChange;
        private Integer quantityAfter;
        private Integer reservedAfter;
        private Integer availableAfter;
        private String referenceType;
        private Long referenceId;
        private String performedByName;
        private String note;
        private Instant createdAt;
    }

    @Data
    public static class CreateSupplierRequest {
        @NotBlank(message = "Mã nhà cung cấp không được để trống")
        @Size(min = 2, max = 50)
        private String code;

        @NotBlank(message = "Tên nhà cung cấp không được để trống")
        @Size(min = 2, max = 200)
        private String name;

        @Size(max = 30)
        private String taxCode;

        @Size(max = 150)
        private String contactPerson;

        @Size(max = 20)
        private String phone;

        @Size(max = 150)
        private String email;

        @Size(max = 300)
        private String address;
    }

    @Data
    public static class GoodsReceiptLineRequest {
        @NotNull(message = "Mã SKU nhập kho là bắt buộc")
        private Long skuId;

        @Min(value = 1, message = "Số lượng nhập phải tối thiểu là 1")
        private int quantity;

        @NotNull(message = "Đơn giá nhập không được để trống")
        @DecimalMin(value = "0", message = "Đơn giá nhập không được âm")
        private BigDecimal unitCost;

        private List<String> imeis;
    }

    @Data
    public static class CreateGoodsReceiptRequest {
        private Long storeId;

        @NotNull(message = "Nhà cung cấp là bắt buộc")
        private Long supplierId;

        @Size(max = 500)
        private String note;

        @NotEmpty(message = "Phiếu nhập kho phải có ít nhất 1 dòng SKU")
        private List<GoodsReceiptLineRequest> items;
    }

    @Data
    public static class StocktakeAdjustRequest {
        private Long storeId;

        @NotNull(message = "Mã SKU kiểm kê là bắt buộc")
        private Long skuId;

        @Min(value = 0, message = "Số lượng tồn thực tế mới không được âm")
        private int newQuantity;

        @NotBlank(message = "Lý do điều chỉnh kiểm kê là bắt buộc")
        @Size(min = 3, max = 255)
        private String reason;

        // Dùng khi kiểm kê tăng/giảm cho sản phẩm Điện thoại (requires_serial = true)
        private List<String> addedImeis;
        private List<String> removedImeis;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExcelImeiParseResultDto {
        private int totalRowsRead;
        private List<String> validImeis;
        private List<Map<String, String>> invalidEntries;
        private Map<String, List<String>> validImeisBySkuCode;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GoodsReceiptItemDto {
        private Long id;
        private Long skuId;
        private String skuCode;
        private String productName;
        private String skuName;
        private Boolean requiresSerial;
        private Integer quantity;
        private BigDecimal unitCost;
        private BigDecimal totalCost;
        private List<String> importedImeis;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GoodsReceiptDetailDto {
        private Long id;
        private String receiptCode;
        private Long supplierId;
        private String supplierCode;
        private String supplierName;
        private Long storeId;
        private String storeCode;
        private String storeName;
        private String storeAddress;
        private Long createdByUserId;
        private String createdByName;
        private String status;
        private Integer totalQuantity;
        private BigDecimal totalCostAmount;
        private String note;
        private Instant completedAt;
        private Instant createdAt;
        private List<GoodsReceiptItemDto> items;
    }

    // =========================================================================
    // CN 20: BẢNG TỒN KHO 2 LỚP CHI TIẾT & SỔ CÁI BIẾN ĐỘNG TỒN KHO
    // =========================================================================

    @Transactional(readOnly = true)
    public List<DetailedInventoryRowDto> getScopedInventories(
            User actor,
            Long requestedStoreId,
            String categorySlug,
            String productType,
            String stockStatus,
            String keyword
    ) {
        Long effectiveStoreId = storeScopeGuard.resolveEffectiveStoreId(actor, requestedStoreId);
        List<StoreInventory> list = storeInventoryRepository.findDetailedByOptionalStoreId(effectiveStoreId);

        String cat = categorySlug != null ? categorySlug.trim().toLowerCase(Locale.ROOT) : "";
        String type = productType != null ? productType.trim().toUpperCase(Locale.ROOT) : "";
        String status = stockStatus != null ? stockStatus.trim().toUpperCase(Locale.ROOT) : "";
        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";

        return list.stream()
                .map(this::toDetailedRow)
                .filter(row -> {
                    if (!cat.isEmpty() && !"ALL".equalsIgnoreCase(cat) && !cat.equalsIgnoreCase(row.getCategorySlug())) {
                        return false;
                    }
                    if (!type.isEmpty() && !"ALL".equals(type) && !type.equals(row.getProductType())) {
                        return false;
                    }
                    if (!status.isEmpty() && !"ALL".equals(status) && !status.equals(row.getStockAlertLevel())) {
                        return false;
                    }
                    if (!kw.isEmpty()) {
                        return row.getSkuCode().toLowerCase(Locale.ROOT).contains(kw)
                                || (row.getBarcode() != null && row.getBarcode().toLowerCase(Locale.ROOT).contains(kw))
                                || row.getProductName().toLowerCase(Locale.ROOT).contains(kw)
                                || row.getSkuName().toLowerCase(Locale.ROOT).contains(kw)
                                || row.getStoreCode().toLowerCase(Locale.ROOT).contains(kw);
                    }
                    return true;
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<String> getAvailableImeisInStore(User actor, Long requestedStoreId, Long skuId) {
        Long storeId = storeScopeGuard.requireTargetStoreId(actor, requestedStoreId);
        return productSerialRepository.findAvailableSerialsByStoreAndSku(storeId, skuId)
                .stream()
                .map(ProductSerial::getSerialNumber)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InventoryTransactionDto> getInventoryLedger(
            User actor,
            Long requestedStoreId,
            Long skuId,
            String transactionType
    ) {
        Long effectiveStoreId = storeScopeGuard.resolveEffectiveStoreId(actor, requestedStoreId);
        List<InventoryTransaction> list = inventoryTransactionRepository.findHistory(effectiveStoreId, skuId);
        Map<Long, String> userNames = userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getId, User::getFullName));

        String txFilter = transactionType != null ? transactionType.trim().toUpperCase(Locale.ROOT) : "";

        return list.stream()
                .filter(tx -> txFilter.isEmpty() || "ALL".equals(txFilter) || txFilter.equals(tx.getTransactionType()))
                .limit(300)
                .map(tx -> InventoryTransactionDto.builder()
                        .id(tx.getId())
                        .storeId(tx.getStore().getId())
                        .storeCode(tx.getStore().getCode())
                        .storeName(tx.getStore().getName())
                        .skuId(tx.getSku().getId())
                        .skuCode(tx.getSku().getSkuCode())
                        .productName(tx.getSku().getProduct().getName())
                        .skuName(tx.getSku().getName())
                        .transactionType(tx.getTransactionType())
                        .quantityChange(tx.getQuantityChange())
                        .reservedChange(tx.getReservedChange())
                        .quantityAfter(tx.getQuantityAfter())
                        .reservedAfter(tx.getReservedAfter())
                        .availableAfter(tx.getQuantityAfter() - tx.getReservedAfter())
                        .referenceType(tx.getReferenceType())
                        .referenceId(tx.getReferenceId())
                        .performedByName(tx.getPerformedByUserId() != null
                                ? userNames.getOrDefault(tx.getPerformedByUserId(), "User #" + tx.getPerformedByUserId())
                                : "Hệ thống")
                        .note(tx.getNote())
                        .createdAt(tx.getCreatedAt())
                        .build())
                .toList();
    }

    // =========================================================================
    // CN 37: NHÀ CUNG CẤP, NHẬP KHO LÔ N IMEI (QUÉT + EXCEL) & ĐIỀU CHỈNH KIỂM KÊ
    // =========================================================================

    @Transactional(readOnly = true)
    public List<Supplier> getSuppliers(User actor) {
        storeScopeGuard.requireStaffOrAdmin(actor);
        return supplierRepository.findByIsActiveTrueOrderByIdAsc();
    }

    @Transactional
    public Supplier createSupplier(User actor, CreateSupplierRequest req) {
        storeScopeGuard.requireStaffOrAdmin(actor);
        String code = req.getCode().trim().toUpperCase(Locale.ROOT);
        if (supplierRepository.existsByCodeIgnoreCase(code)) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_SUPPLIER_CODE",
                    "Mã nhà cung cấp '" + code + "' đã tồn tại.");
        }
        return supplierRepository.save(Supplier.builder()
                .code(code)
                .name(req.getName().trim())
                .taxCode(req.getTaxCode())
                .contactPerson(req.getContactPerson())
                .phone(req.getPhone())
                .email(req.getEmail())
                .address(req.getAddress())
                .isActive(true)
                .build());
    }

    /**
     * Sinh file Excel (.xlsx) mẫu chuẩn để Thủ kho tải về và điền danh sách lô N mã IMEI (CN 37 Bước 4b).
     */
    public byte[] generateImeiExcelTemplate() {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Danh_Sach_IMEI_Nhap_Kho");

            CellStyle headerStyle = wb.createCellStyle();
            Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);

            Row header = sheet.createRow(0);
            String[] cols = {"STT", "SKU_CODE", "IMEI_15_SO"};
            for (int i = 0; i < cols.length; i++) {
                Cell c = header.createCell(i);
                c.setCellValue(cols[i]);
                c.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, 7000);
            }

            // Dòng ví dụ minh họa với 2 mã IMEI 15 số chuẩn thuật toán Luhn
            long seed = (System.currentTimeMillis() / 1000) % 900000 + 100000;
            String sampleImei1 = ImeiValidator.from14DigitsWithCheckDigit("35991100" + String.format("%06d", seed));
            String sampleImei2 = ImeiValidator.from14DigitsWithCheckDigit("35991100" + String.format("%06d", seed + 1));

            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue(1);
            r1.createCell(1).setCellValue("IP16PM-256-TITAN-TN");
            r1.createCell(2).setCellValue(sampleImei1);

            Row r2 = sheet.createRow(2);
            r2.createCell(0).setCellValue(2);
            r2.createCell(1).setCellValue("IP16PM-256-TITAN-TN");
            r2.createCell(2).setCellValue(sampleImei2);

            wb.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "EXCEL_TEMPLATE_ERROR",
                    "Không thể khởi tạo tệp mẫu Excel danh sách IMEI.");
        }
    }

    /**
     * Đọc & kiểm tra tính hợp lệ Luhn + trùng lặp cho file Excel (.xlsx) hoặc CSV danh sách N mã IMEI tải lên (CN 37 Bước 4b & 5).
     */
    @Transactional(readOnly = true)
    public ExcelImeiParseResultDto parseAndValidateImeiFile(User actor, MultipartFile file) {
        storeScopeGuard.requireStaffOrAdmin(actor);
        if (file == null || file.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Vui lòng chọn tệp Excel (.xlsx) hoặc CSV danh sách IMEI.");
        }

        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
        List<String[]> rawPairs = new ArrayList<>(); // [skuCode, imei]

        try {
            if (fileName.endsWith(".xlsx")) {
                DataFormatter formatter = new DataFormatter();
                try (Workbook wb = new XSSFWorkbook(file.getInputStream())) {
                    Sheet sheet = wb.getSheetAt(0);
                    for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                        Row row = sheet.getRow(r);
                        if (row == null) continue;
                        List<String> cells = new ArrayList<>();
                        for (int c = 0; c < row.getLastCellNum(); c++) {
                            Cell cell = row.getCell(c);
                            String val = cell != null ? formatter.formatCellValue(cell).trim() : "";
                            if (!val.isEmpty()) cells.add(val);
                        }
                        extractSkuAndImeiFromCells(cells, r == 0, rawPairs);
                    }
                }
            } else {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    int lineIdx = 0;
                    while ((line = br.readLine()) != null) {
                        String trimmed = line.replace("\uFEFF", "").trim();
                        if (trimmed.isEmpty()) continue;
                        String[] parts = trimmed.split("[,;\\t]+");
                        List<String> cells = Arrays.stream(parts).map(String::trim).filter(s -> !s.isEmpty()).toList();
                        extractSkuAndImeiFromCells(cells, lineIdx == 0, rawPairs);
                        lineIdx++;
                    }
                }
            }
        } catch (Exception e) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_EXCEL_FORMAT",
                    "Không thể đọc tệp danh sách IMEI. Vui lòng sử dụng đúng mẫu Excel (.xlsx) hoặc CSV.");
        }

        Set<String> allCandidateImeis = rawPairs.stream().map(p -> p[1]).collect(Collectors.toSet());
        Set<String> existingInDb = allCandidateImeis.isEmpty()
                ? Set.of()
                : new HashSet<>(productSerialRepository.findExistingSerialNumbers(allCandidateImeis));

        Set<String> seenInBatch = new HashSet<>();
        List<String> validImeis = new ArrayList<>();
        List<Map<String, String>> invalidEntries = new ArrayList<>();
        Map<String, List<String>> validBySku = new LinkedHashMap<>();

        for (String[] pair : rawPairs) {
            String skuCode = pair[0];
            String imei = pair[1];

            if (!ImeiValidator.is15Digits(imei)) {
                invalidEntries.add(Map.of("imei", imei, "reason", "Không đủ hoặc sai định dạng 15 chữ số"));
            } else if (!ImeiValidator.isValidLuhn15(imei)) {
                invalidEntries.add(Map.of("imei", imei, "reason", "Sai số kiểm tra thuật toán Luhn 15 số"));
            } else if (!seenInBatch.add(imei)) {
                invalidEntries.add(Map.of("imei", imei, "reason", "Bị trùng lặp trong tệp tải lên"));
            } else if (existingInDb.contains(imei)) {
                invalidEntries.add(Map.of("imei", imei, "reason", "Mã IMEI đã tồn tại trong CSDL"));
            } else {
                validImeis.add(imei);
                if (!skuCode.isEmpty()) {
                    validBySku.computeIfAbsent(skuCode.toUpperCase(Locale.ROOT), k -> new ArrayList<>()).add(imei);
                }
            }
        }

        return ExcelImeiParseResultDto.builder()
                .totalRowsRead(rawPairs.size())
                .validImeis(validImeis)
                .invalidEntries(invalidEntries)
                .validImeisBySkuCode(validBySku)
                .build();
    }

    private void extractSkuAndImeiFromCells(List<String> cells, boolean isFirstRow, List<String[]> outPairs) {
        if (cells.isEmpty()) return;
        if (isFirstRow) {
            String joinedUpper = String.join(" ", cells).toUpperCase(Locale.ROOT);
            if (joinedUpper.contains("IMEI") || joinedUpper.contains("SKU") || joinedUpper.contains("STT")) {
                return;
            }
        }
        if (cells.size() == 1) {
            outPairs.add(new String[]{"", cells.get(0)});
        } else if (cells.size() == 2) {
            // Có thể là [STT, IMEI] hoặc [SKU_CODE, IMEI]
            if (cells.get(0).matches("^[0-9]{1,5}$")) {
                outPairs.add(new String[]{"", cells.get(1)});
            } else {
                outPairs.add(new String[]{cells.get(0), cells.get(1)});
            }
        } else {
            outPairs.add(new String[]{cells.get(1), cells.get(2)});
        }
    }

    /**
     * CN 37 Bước 1-7: Tạo Phiếu nhập kho, kiểm tra Luhn 15 số cho toàn bộ lô N IMEI, tăng quantity (+N) & lưu product_serials (IN_STOCK).
     */
    @Transactional
    public GoodsReceiptDetailDto createGoodsReceipt(User actor, CreateGoodsReceiptRequest req) {
        Long storeId = storeScopeGuard.requireTargetStoreId(actor, req.getStoreId());
        Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy chi nhánh nhập kho."));
        Supplier supplier = supplierRepository.findById(req.getSupplierId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy nhà cung cấp."));

        Set<Long> seenSkus = new HashSet<>();
        Set<String> allBatchImeis = new LinkedHashSet<>();
        for (GoodsReceiptLineRequest line : req.getItems()) {
            if (!seenSkus.add(line.getSkuId())) {
                throw new AppException(HttpStatus.BAD_REQUEST, "DUPLICATE_SKU_IN_RECEIPT",
                        "Mỗi biến thể SKU chỉ xuất hiện 1 dòng trên cùng một Phiếu nhập kho (vui lòng cộng dồn số lượng).");
            }
        }

        List<Long> sortedSkuIds = seenSkus.stream().sorted().toList();
        Map<Long, ProductSku> skuMap = productSkuRepository.findByIdInWithProduct(sortedSkuIds)
                .stream()
                .collect(Collectors.toMap(ProductSku::getId, s -> s));
        if (skuMap.size() != sortedSkuIds.size()) {
            throw new AppException(HttpStatus.NOT_FOUND, "Có biến thể SKU không tồn tại.");
        }

        Map<Long, List<String>> validatedImeisBySku = new LinkedHashMap<>();
        int totalQty = 0;
        BigDecimal totalCost = BigDecimal.ZERO;

        for (GoodsReceiptLineRequest line : req.getItems()) {
            ProductSku sku = skuMap.get(line.getSkuId());
            Product prod = sku.getProduct();
            int qty = line.getQuantity();
            List<String> cleanedImeis = line.getImeis() != null
                    ? line.getImeis().stream().filter(Objects::nonNull).map(String::trim).filter(s -> !s.isEmpty()).toList()
                    : List.of();

            if (Boolean.TRUE.equals(prod.getRequiresSerial())) {
                // CN 37 Bước 3: Bắt buộc nạp đủ đúng N mã IMEI tương ứng
                if (cleanedImeis.size() != qty) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "RECEIPT_IMEI_COUNT_MISMATCH",
                            "Sản phẩm '" + prod.getName() + " (" + sku.getName()
                                    + ")' có số lượng nhập là " + qty + ", vui lòng nhập đủ "
                                    + qty + " mã IMEI (hiện có " + cleanedImeis.size() + " mã).");
                }
                for (String imei : cleanedImeis) {
                    if (!ImeiValidator.is15Digits(imei)) {
                        throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_FORMAT",
                                "Mã IMEI '" + imei + "' không hợp lệ (phải gồm đúng 15 chữ số).");
                    }
                    if (!ImeiValidator.isValidLuhn15(imei)) {
                        throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_LUHN",
                                "Mã IMEI '" + imei + "' không hợp lệ theo chuẩn kiểm tra 15 chữ số.");
                    }
                    if (!allBatchImeis.add(imei)) {
                        throw new AppException(HttpStatus.BAD_REQUEST, "DUPLICATE_IMEI_IN_BATCH",
                                "Mã IMEI '" + imei + "' bị trùng lặp trong lô nhập kho.");
                    }
                }
                validatedImeisBySku.put(sku.getId(), cleanedImeis);
            } else if (!cleanedImeis.isEmpty()) {
                throw new AppException(HttpStatus.BAD_REQUEST, "ACCESSORY_NO_IMEI",
                        "Sản phẩm '" + sku.getName() + "' là phụ kiện/linh kiện, không nhập mã IMEI.");
            }

            totalQty += qty;
            totalCost = totalCost.add(line.getUnitCost().multiply(BigDecimal.valueOf(qty)));
        }

        // CN 37 Bước 5: Kiểm tra chưa từng tồn tại trong DB
        if (!allBatchImeis.isEmpty()) {
            List<String> existing = productSerialRepository.findExistingSerialNumbers(allBatchImeis);
            if (!existing.isEmpty()) {
                throw new AppException(HttpStatus.CONFLICT, "IMEI_ALREADY_EXISTS_IN_DB",
                        "Các mã IMEI sau đã tồn tại trong CSDL, không thể nhập trùng: " + String.join(", ", existing));
            }
        }

        Instant now = Instant.now();
        String receiptCode = "PNK-" + LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).format(CODE_DATE_FMT)
                + "-" + String.format("%05d", (int) (Math.random() * 100_000));

        GoodsReceipt receipt = goodsReceiptRepository.save(GoodsReceipt.builder()
                .receiptCode(receiptCode)
                .supplier(supplier)
                .store(store)
                .createdByUserId(actor.getId())
                .approvedByUserId(actor.getId())
                .status("COMPLETED")
                .totalQuantity(totalQty)
                .totalCostAmount(totalCost)
                .note(req.getNote())
                .completedAt(now)
                .build());

        for (GoodsReceiptLineRequest line : req.getItems()) {
            ProductSku sku = skuMap.get(line.getSkuId());
            Product prod = sku.getProduct();
            int qty = line.getQuantity();

            goodsReceiptItemRepository.save(GoodsReceiptItem.builder()
                    .goodsReceiptId(receipt.getId())
                    .sku(sku)
                    .quantity(qty)
                    .unitCost(line.getUnitCost())
                    .build());

            // Khóa dòng Pessimistic Lock hoặc khởi tạo dòng tồn kho mới cho cặp (store_id, sku_id)
            StoreInventory inv = storeInventoryRepository.findByStoreIdAndSkuIdForUpdate(storeId, sku.getId())
                    .orElseGet(() -> StoreInventory.builder()
                            .store(store)
                            .sku(sku)
                            .quantity(0)
                            .reservedQuantity(0)
                            .transferHoldQuantity(0)
                            .lowStockThreshold(5)
                            .build());

            int nextQty = inv.getQuantity() + qty;
            inv.setQuantity(nextQty);
            storeInventoryRepository.save(inv);

            inventoryTransactionRepository.save(InventoryTransaction.builder()
                    .store(store)
                    .sku(sku)
                    .transactionType("GOODS_RECEIPT_IN")
                    .quantityChange(qty)
                    .reservedChange(0)
                    .transferHoldChange(0)
                    .quantityAfter(nextQty)
                    .reservedAfter(inv.getReservedQuantity())
                    .referenceType("GOODS_RECEIPT")
                    .referenceId(receipt.getId())
                    .performedByUserId(actor.getId())
                    .note("Nhập kho theo phiếu " + receiptCode)
                    .build());

            List<String> imeis = validatedImeisBySku.getOrDefault(sku.getId(), List.of());
            short wMonths = prod.getWarrantyMonths() != null ? prod.getWarrantyMonths() : 12;
            for (String imei : imeis) {
                productSerialRepository.save(ProductSerial.builder()
                        .serialNumber(imei)
                        .isImeiLuhnValid(true)
                        .sku(sku)
                        .currentStoreId(storeId)
                        .goodsReceiptId(receipt.getId())
                        .status("IN_STOCK")
                        .warrantyMonths(wMonths)
                        .warrantyStatus("NOT_ACTIVATED")
                        .note("Nhập kho phiếu " + receiptCode)
                        .build());
            }
        }

        return getGoodsReceiptDetail(actor, receipt.getId());
    }

    @Transactional(readOnly = true)
    public List<GoodsReceiptDetailDto> getGoodsReceipts(User actor, Long requestedStoreId) {
        Long effectiveStoreId = storeScopeGuard.resolveEffectiveStoreId(actor, requestedStoreId);
        List<GoodsReceipt> receipts = goodsReceiptRepository.findByOptionalStoreId(effectiveStoreId);
        if (receipts.isEmpty()) return List.of();

        Map<Long, String> userNames = userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getId, User::getFullName));
        List<Long> rIds = receipts.stream().map(GoodsReceipt::getId).toList();
        Map<Long, List<GoodsReceiptItem>> itemsByReceipt = goodsReceiptItemRepository.findByGoodsReceiptIdInWithSku(rIds)
                .stream()
                .collect(Collectors.groupingBy(GoodsReceiptItem::getGoodsReceiptId));

        return receipts.stream()
                .map(gr -> toReceiptDto(gr, itemsByReceipt.getOrDefault(gr.getId(), List.of()), Map.of(), userNames))
                .toList();
    }

    @Transactional(readOnly = true)
    public GoodsReceiptDetailDto getGoodsReceiptDetail(User actor, Long receiptId) {
        GoodsReceipt gr = goodsReceiptRepository.findByIdWithDetails(receiptId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy phiếu nhập kho #" + receiptId));
        storeScopeGuard.assertCanAccessStore(actor, gr.getStore().getId());

        List<GoodsReceiptItem> items = goodsReceiptItemRepository.findByGoodsReceiptIdWithSku(receiptId);
        Map<Long, List<String>> imeisBySku = productSerialRepository.findByGoodsReceiptIdWithSku(receiptId)
                .stream()
                .collect(Collectors.groupingBy(
                        ps -> ps.getSku().getId(),
                        Collectors.mapping(ProductSerial::getSerialNumber, Collectors.toList())
                ));
        Map<Long, String> userNames = userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getId, User::getFullName));

        return toReceiptDto(gr, items, imeisBySku, userNames);
    }

    /**
     * CN 37 Bước 2 & CN 20 Bước 6: Điều chỉnh kiểm kê tăng/giảm (ràng buộc cứng newQuantity >= reservedQuantity).
     */
    @Transactional
    public DetailedInventoryRowDto adjustStocktake(User actor, StocktakeAdjustRequest req) {
        Long storeId = storeScopeGuard.requireTargetStoreId(actor, req.getStoreId());
        Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy chi nhánh kiểm kê."));
        ProductSku sku = productSkuRepository.findByIdWithProduct(req.getSkuId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy biến thể SKU."));

        StoreInventory inv = storeInventoryRepository.findByStoreIdAndSkuIdForUpdate(storeId, sku.getId())
                .orElseGet(() -> StoreInventory.builder()
                        .store(store)
                        .sku(sku)
                        .quantity(0)
                        .reservedQuantity(0)
                        .transferHoldQuantity(0)
                        .lowStockThreshold(5)
                        .build());

        int currentQty = inv.getQuantity();
        int reservedQty = inv.getReservedQuantity();
        int newQty = req.getNewQuantity();

        if (newQty < reservedQty) {
            throw new AppException(HttpStatus.BAD_REQUEST, "STOCKTAKE_BELOW_RESERVED",
                    "Số lượng kiểm kê mới (" + newQty
                            + ") không được nhỏ hơn số lượng đang giữ cho đơn hàng (" + reservedQty + ").");
        }

        int delta = newQty - currentQty;
        if (delta == 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "STOCKTAKE_NO_CHANGE",
                    "Số lượng kiểm kê mới trùng với tồn vật lý hiện tại (" + currentQty + ").");
        }

        if (Boolean.TRUE.equals(sku.getProduct().getRequiresSerial())) {
            if (delta > 0) {
                List<String> added = req.getAddedImeis() != null
                        ? req.getAddedImeis().stream().filter(Objects::nonNull).map(String::trim).filter(s -> !s.isEmpty()).toList()
                        : List.of();
                if (added.size() != delta) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "STOCKTAKE_IMEI_ADD_MISMATCH",
                            "Kiểm kê tăng +" + delta + " máy Điện thoại yêu cầu khai báo đủ đúng " + delta + " mã IMEI 15 số chuẩn Luhn.");
                }
                Set<String> uniqueCheck = new HashSet<>();
                for (String imei : added) {
                    if (!ImeiValidator.isValidLuhn15(imei)) {
                        throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_LUHN",
                                "Mã IMEI kiểm kê bổ sung '" + imei + "' không thỏa thuật toán Luhn 15 số.");
                    }
                    if (!uniqueCheck.add(imei)) {
                        throw new AppException(HttpStatus.BAD_REQUEST, "DUPLICATE_IMEI", "Mã IMEI bị trùng: " + imei);
                    }
                }
                List<String> existing = productSerialRepository.findExistingSerialNumbers(uniqueCheck);
                if (!existing.isEmpty()) {
                    throw new AppException(HttpStatus.CONFLICT, "IMEI_ALREADY_EXISTS",
                            "Mã IMEI đã tồn tại trong CSDL: " + String.join(", ", existing));
                }
                short wMonths = sku.getProduct().getWarrantyMonths() != null ? sku.getProduct().getWarrantyMonths() : 12;
                for (String imei : added) {
                    productSerialRepository.save(ProductSerial.builder()
                            .serialNumber(imei)
                            .isImeiLuhnValid(true)
                            .sku(sku)
                            .currentStoreId(storeId)
                            .status("IN_STOCK")
                            .warrantyMonths(wMonths)
                            .warrantyStatus("NOT_ACTIVATED")
                            .note("Bổ sung kiểm kê: " + req.getReason().trim())
                            .build());
                }
            } else {
                int removeNeeded = Math.abs(delta);
                List<String> removed = req.getRemovedImeis() != null
                        ? req.getRemovedImeis().stream().filter(Objects::nonNull).map(String::trim).filter(s -> !s.isEmpty()).toList()
                        : List.of();
                if (removed.size() != removeNeeded) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "STOCKTAKE_IMEI_REMOVE_MISMATCH",
                            "Kiểm kê giảm -" + removeNeeded + " máy Điện thoại yêu cầu chọn đúng " + removeNeeded + " mã IMEI đang IN_STOCK bị hao hụt/xuất hủy.");
                }
                List<ProductSerial> locked = productSerialRepository.findBySerialNumberInForUpdate(removed);
                if (locked.size() != removeNeeded) {
                    throw new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đầy đủ các mã IMEI cần điều chỉnh giảm.");
                }
                for (ProductSerial ps : locked) {
                    if (!ps.getSku().getId().equals(sku.getId()) || !"IN_STOCK".equals(ps.getStatus()) || !storeId.equals(ps.getCurrentStoreId())) {
                        throw new AppException(HttpStatus.CONFLICT, "SERIAL_NOT_AVAILABLE_FOR_STOCKTAKE",
                                "Mã IMEI '" + ps.getSerialNumber() + "' không ở trạng thái IN_STOCK tại chi nhánh này.");
                    }
                    ps.setStatus("RETURNED_TO_SUPPLIER");
                    ps.setCurrentStoreId(null);
                    ps.setNote("Điều chỉnh giảm kiểm kê: " + req.getReason().trim());
                    productSerialRepository.save(ps);
                }
            }
        }

        inv.setQuantity(newQty);
        StoreInventory saved = storeInventoryRepository.save(inv);

        inventoryTransactionRepository.save(InventoryTransaction.builder()
                .store(store)
                .sku(sku)
                .transactionType("STOCKTAKE_ADJUST")
                .quantityChange(delta)
                .reservedChange(0)
                .transferHoldChange(0)
                .quantityAfter(newQty)
                .reservedAfter(reservedQty)
                .referenceType("STOCKTAKE")
                .referenceId(saved.getId())
                .performedByUserId(actor.getId())
                .note("Biên bản kiểm kê (" + (delta > 0 ? "+" + delta : delta) + "): " + req.getReason().trim())
                .build());

        // Tải lại dòng đầy đủ thông tin category/brand để trả về
        return storeInventoryRepository.findDetailedByOptionalStoreId(storeId).stream()
                .filter(si -> si.getId().equals(saved.getId()))
                .findFirst()
                .map(this::toDetailedRow)
                .orElseThrow();
    }

    private DetailedInventoryRowDto toDetailedRow(StoreInventory si) {
        Store st = si.getStore();
        ProductSku sk = si.getSku();
        Product p = sk.getProduct();
        int avail = si.getQuantity() - si.getReservedQuantity();
        int threshold = si.getLowStockThreshold() != null ? si.getLowStockThreshold() : 5;
        String alertLevel = avail <= 0 ? "OUT_OF_STOCK" : (avail <= threshold ? "LOW_STOCK" : "IN_STOCK");

        return DetailedInventoryRowDto.builder()
                .id(si.getId())
                .storeId(st.getId())
                .storeCode(st.getCode())
                .storeName(st.getName())
                .skuId(sk.getId())
                .skuCode(sk.getSkuCode())
                .barcode(sk.getBarcode())
                .productName(p.getName())
                .skuName(sk.getName())
                .categoryName(p.getCategory().getName())
                .categorySlug(p.getCategory().getSlug())
                .brandName(p.getBrand().getName())
                .productType(p.getProductType())
                .requiresSerial(p.getRequiresSerial())
                .quantity(si.getQuantity())
                .reservedQuantity(si.getReservedQuantity())
                .transferHoldQuantity(si.getTransferHoldQuantity())
                .availableQuantity(avail)
                .lowStockThreshold(threshold)
                .stockAlertLevel(alertLevel)
                .updatedAt(si.getUpdatedAt())
                .build();
    }

    private GoodsReceiptDetailDto toReceiptDto(
            GoodsReceipt gr,
            List<GoodsReceiptItem> items,
            Map<Long, List<String>> imeisBySku,
            Map<Long, String> userNames
    ) {
        List<GoodsReceiptItemDto> itemDtos = items.stream().map(i -> {
            BigDecimal lineCost = i.getTotalCost() != null
                    ? i.getTotalCost()
                    : i.getUnitCost().multiply(BigDecimal.valueOf(i.getQuantity()));
            return GoodsReceiptItemDto.builder()
                    .id(i.getId())
                    .skuId(i.getSku().getId())
                    .skuCode(i.getSku().getSkuCode())
                    .productName(i.getSku().getProduct().getName())
                    .skuName(i.getSku().getName())
                    .requiresSerial(i.getSku().getProduct().getRequiresSerial())
                    .quantity(i.getQuantity())
                    .unitCost(i.getUnitCost())
                    .totalCost(lineCost)
                    .importedImeis(imeisBySku.getOrDefault(i.getSku().getId(), List.of()))
                    .build();
        }).toList();

        return GoodsReceiptDetailDto.builder()
                .id(gr.getId())
                .receiptCode(gr.getReceiptCode())
                .supplierId(gr.getSupplier().getId())
                .supplierCode(gr.getSupplier().getCode())
                .supplierName(gr.getSupplier().getName())
                .storeId(gr.getStore().getId())
                .storeCode(gr.getStore().getCode())
                .storeName(gr.getStore().getName())
                .storeAddress(gr.getStore().getAddress())
                .createdByUserId(gr.getCreatedByUserId())
                .createdByName(userNames.getOrDefault(gr.getCreatedByUserId(), "User #" + gr.getCreatedByUserId()))
                .status(gr.getStatus())
                .totalQuantity(gr.getTotalQuantity())
                .totalCostAmount(gr.getTotalCostAmount())
                .note(gr.getNote())
                .completedAt(gr.getCompletedAt())
                .createdAt(gr.getCreatedAt())
                .items(itemDtos)
                .build();
    }
}
