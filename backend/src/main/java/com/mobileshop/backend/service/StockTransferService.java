package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import com.mobileshop.backend.util.ImeiValidator;
import com.mobileshop.backend.util.TextFormatUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * CN 38: Luân chuyển Kho Liên Chi nhánh (Stock Transfer Order).
 * Quy trình chuẩn:
 * 1. Tạo lệnh điều chuyển (PENDING): Showroom xuất A -> Showroom nhận B.
 * 2. Showroom A xác nhận giữ điều chuyển (TRANSFER_HOLD): Khóa dòng Pessimistic Lock,
 *    tăng đồng thời reserved_quantity (+N) và transfer_hold_quantity (+N) tại Showroom A.
 * 3. Nhân viên Showroom A quét đủ N mã IMEI xuất kho -> chuyển lệnh sang IN_TRANSIT (cả N mã IMEI mang trạng thái IN_TRANSIT).
 * 4. Nhân viên Showroom B quét đối soát đủ 100% N mã IMEI thực nhận -> chuyển lệnh sang COMPLETED:
 *    trừ quantity (-N), giảm reserved_quantity (-N) & transfer_hold_quantity (-N) tại Showroom A;
 *    tăng quantity (+N) tại Showroom B; đổi current_store_id của cả N mã IMEI sang Showroom B ở trạng thái IN_STOCK.
 */
@Service
@RequiredArgsConstructor
public class StockTransferService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final StockTransferRepository stockTransferRepository;
    private final StockTransferItemRepository stockTransferItemRepository;
    private final StockTransferSerialRepository stockTransferSerialRepository;
    private final StoreRepository storeRepository;
    private final StoreInventoryRepository storeInventoryRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final ProductSkuRepository productSkuRepository;
    private final ProductSerialRepository productSerialRepository;
    private final StoreScopeGuard storeScopeGuard;

    @Data
    public static class TransferItemInput {
        @NotNull(message = "Mã SKU điều chuyển là bắt buộc")
        private Long skuId;

        @Min(value = 1, message = "Số lượng điều chuyển tối thiểu là 1")
        private int quantity;
    }

    @Data
    public static class CreateTransferRequest {
        @NotNull(message = "Chi nhánh xuất kho là bắt buộc")
        private Long fromStoreId;

        @NotNull(message = "Chi nhánh nhận kho là bắt buộc")
        private Long toStoreId;

        @NotEmpty(message = "Phiếu điều chuyển phải có ít nhất 1 biến thể SKU")
        @Valid
        private List<TransferItemInput> items;

        private String note;
    }

    @Data
    public static class ScanTransferImeiRequest {
        @NotBlank(message = "Mã IMEI không được để trống")
        private String serialNumber;
    }

    @Data
    public static class ReceiveTransferRequest {
        private List<String> scannedImeis;
        private String note;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TransferSerialDto {
        private Long id;
        private Long serialId;
        private String serialNumber;
        private Instant scannedOutAt;
        private Instant scannedInAt;
        private Boolean isReceivedVerified;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TransferItemDto {
        private Long id;
        private Long skuId;
        private String skuCode;
        private String productName;
        private String skuName;
        private Boolean requiresSerial;
        private Integer requestedQuantity;
        private Integer shippedQuantity;
        private Integer receivedQuantity;
        private List<TransferSerialDto> serials;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StockTransferDto {
        private Long id;
        private String transferCode;
        private Long fromStoreId;
        private String fromStoreCode;
        private String fromStoreName;
        private String fromStoreAddress;
        private Long toStoreId;
        private String toStoreCode;
        private String toStoreName;
        private String toStoreAddress;
        private String status;
        private String note;
        private Instant approvedAt;
        private Instant shippedAt;
        private Instant receivedAt;
        private Instant createdAt;
        private List<TransferItemDto> items;
    }

    @Transactional(readOnly = true)
    public List<StockTransferDto> listTransfers(User actor, Long storeIdFilter, String statusFilter) {
        storeScopeGuard.requireStaffOrAdmin(actor);
        List<StockTransfer> transfers;
        if (actor.getRole() == Role.STAFF) {
            Long staffStoreId = storeScopeGuard.requireTargetStoreId(actor, null);
            if (storeIdFilter != null && !storeIdFilter.equals(staffStoreId)) {
                throw new AppException(HttpStatus.FORBIDDEN, "Nhân viên chỉ được xem phiếu điều chuyển liên quan đến chi nhánh của mình.");
            }
            transfers = stockTransferRepository.findByStoreInvolved(staffStoreId);
        } else if (storeIdFilter != null) {
            transfers = stockTransferRepository.findByStoreInvolved(storeIdFilter);
        } else {
            transfers = stockTransferRepository.findAllWithStores();
        }

        String st = statusFilter != null ? statusFilter.trim().toUpperCase(Locale.ROOT) : "";
        List<StockTransfer> filtered = transfers.stream()
                .filter(t -> st.isEmpty() || "ALL".equals(st) || st.equals(t.getStatus()))
                .toList();

        return filtered.stream().map(this::mapTransferToDto).toList();
    }

    @Transactional(readOnly = true)
    public StockTransferDto getTransferDetail(User actor, Long transferId) {
        storeScopeGuard.requireStaffOrAdmin(actor);
        StockTransfer t = stockTransferRepository.findByIdWithStores(transferId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy phiếu điều chuyển #" + transferId));
        assertCanViewTransfer(actor, t);
        return mapTransferToDto(t);
    }

    @Transactional
    public StockTransferDto createTransfer(User actor, CreateTransferRequest req) {
        storeScopeGuard.requireStaffOrAdmin(actor);
        if (req.getFromStoreId().equals(req.getToStoreId())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "SAME_STORE_TRANSFER",
                    "Chi nhánh xuất kho và chi nhánh nhận kho phải khác nhau.");
        }

        if (actor.getRole() == Role.STAFF) {
            Long staffStore = storeScopeGuard.requireTargetStoreId(actor, null);
            if (!staffStore.equals(req.getFromStoreId()) && !staffStore.equals(req.getToStoreId())) {
                throw new AppException(HttpStatus.FORBIDDEN,
                        "Nhân viên chi nhánh chỉ được tạo lệnh điều chuyển đi từ hoặc về chi nhánh của mình.");
            }
        }

        Store fromStore = storeRepository.findById(req.getFromStoreId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy chi nhánh xuất kho."));
        Store toStore = storeRepository.findById(req.getToStoreId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy chi nhánh nhận kho."));

        Map<Long, Integer> qtyBySku = new LinkedHashMap<>();
        for (TransferItemInput in : req.getItems()) {
            qtyBySku.merge(in.getSkuId(), in.getQuantity(), Integer::sum);
        }

        Map<Long, ProductSku> skuMap = productSkuRepository.findByIdInWithProduct(qtyBySku.keySet())
                .stream()
                .collect(Collectors.toMap(ProductSku::getId, s -> s));
        if (skuMap.size() != qtyBySku.size()) {
            throw new AppException(HttpStatus.NOT_FOUND, "Có biến thể SKU không tồn tại.");
        }

        String code = "TRF-" + LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).format(DATE_FMT)
                + "-" + String.format("%05d", (int) (Math.random() * 100_000));

        StockTransfer transfer = stockTransferRepository.save(StockTransfer.builder()
                .transferCode(code)
                .fromStore(fromStore)
                .toStore(toStore)
                .status("PENDING")
                .createdByUserId(actor.getId())
                .note(req.getNote())
                .build());

        for (Map.Entry<Long, Integer> e : qtyBySku.entrySet()) {
            stockTransferItemRepository.save(StockTransferItem.builder()
                    .stockTransferId(transfer.getId())
                    .sku(skuMap.get(e.getKey()))
                    .requestedQuantity(e.getValue())
                    .shippedQuantity(0)
                    .receivedQuantity(0)
                    .build());
        }

        return mapTransferToDto(transfer);
    }

    /**
     * CN 38 Bước 2: Showroom A tiếp nhận lệnh -> Khóa số lượng sang TRANSFER_HOLD
     * (tăng reserved_quantity +N và transfer_hold_quantity +N dưới Pessimistic Lock).
     */
    @Transactional
    public StockTransferDto holdStockAtSourceStore(User actor, Long transferId) {
        StockTransfer t = stockTransferRepository.findByIdForUpdate(transferId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy phiếu điều chuyển #" + transferId));
        storeScopeGuard.assertCanAccessStore(actor, t.getFromStore().getId());

        if (!"PENDING".equals(t.getStatus()) && !"APPROVED".equals(t.getStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "INVALID_TRANSFER_STATUS",
                    "Chỉ các phiếu điều chuyển ở trạng thái PENDING mới được khóa giữ tồn xuất kho.");
        }

        List<StockTransferItem> items = stockTransferItemRepository.findByStockTransferIdWithSku(transferId);
        List<Long> sortedSkus = items.stream().map(i -> i.getSku().getId()).sorted().toList();
        Map<Long, StoreInventory> lockedInv = storeInventoryRepository
                .findByStoreIdAndSkuIdInForUpdate(t.getFromStore().getId(), sortedSkus)
                .stream()
                .collect(Collectors.toMap(si -> si.getSku().getId(), si -> si));

        for (StockTransferItem item : items) {
            StoreInventory inv = lockedInv.get(item.getSku().getId());
            int avail = inv != null ? inv.getAvailableQuantity() : 0;
            if (inv == null || avail < item.getRequestedQuantity()) {
                throw new AppException(HttpStatus.CONFLICT, "INSUFFICIENT_SOURCE_STOCK",
                        "Kho xuất " + t.getFromStore().getName() + " không đủ tồn khả dụng cho '"
                                + item.getSku().getName() + "' (Cần " + item.getRequestedQuantity() + ", khả dụng " + Math.max(0, avail) + ").");
            }
        }

        for (StockTransferItem item : items) {
            StoreInventory inv = lockedInv.get(item.getSku().getId());
            int qty = item.getRequestedQuantity();
            int nextReserved = inv.getReservedQuantity() + qty;
            int nextHold = inv.getTransferHoldQuantity() + qty;
            inv.setReservedQuantity(nextReserved);
            inv.setTransferHoldQuantity(nextHold);
            storeInventoryRepository.save(inv);

            inventoryTransactionRepository.save(InventoryTransaction.builder()
                    .store(t.getFromStore())
                    .sku(item.getSku())
                    .transactionType("TRANSFER_HOLD_LOCK")
                    .quantityChange(0)
                    .reservedChange(qty)
                    .transferHoldChange(qty)
                    .quantityAfter(inv.getQuantity())
                    .reservedAfter(nextReserved)
                    .referenceType("STOCK_TRANSFER")
                    .referenceId(t.getId())
                    .performedByUserId(actor.getId())
                    .note("Khóa giữ điều chuyển kho " + t.getTransferCode())
                    .build());
        }

        t.setStatus("TRANSFER_HOLD");
        t.setApprovedByUserId(actor.getId());
        t.setApprovedAt(Instant.now());
        stockTransferRepository.save(t);
        return mapTransferToDto(t);
    }

    /**
     * CN 38 Bước 3: Quét mã IMEI xuất đi tại Showroom A (chuyển IMEI sang IN_TRANSIT).
     */
    @Transactional
    public StockTransferDto scanOutSerialAtSourceStore(
            User actor,
            Long transferId,
            Long transferItemId,
            ScanTransferImeiRequest req
    ) {
        StockTransfer t = stockTransferRepository.findByIdForUpdate(transferId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy phiếu điều chuyển #" + transferId));
        storeScopeGuard.assertCanAccessStore(actor, t.getFromStore().getId());

        if (!"TRANSFER_HOLD".equals(t.getStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "TRANSFER_NOT_IN_HOLD",
                    "Vui lòng bấm 'Tiếp nhận & Khóa tồn xuất' trước khi quét mã IMEI xuất kho.");
        }

        List<StockTransferItem> items = stockTransferItemRepository.findByStockTransferIdWithSku(transferId);
        StockTransferItem targetItem = items.stream()
                .filter(i -> i.getId().equals(transferItemId))
                .findFirst()
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy dòng sản phẩm trong phiếu điều chuyển."));

        if (!Boolean.TRUE.equals(targetItem.getSku().getProduct().getRequiresSerial())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "ITEM_NO_SERIAL",
                    "Sản phẩm phụ kiện này không yêu cầu quét mã IMEI.");
        }

        List<StockTransferSerial> scanned = stockTransferSerialRepository
                .findByStockTransferItemIdInWithSerial(List.of(targetItem.getId()));
        if (scanned.size() >= targetItem.getRequestedQuantity()) {
            throw new AppException(HttpStatus.CONFLICT, "TRANSFER_SERIAL_QUOTA_FULL",
                    "Dòng sản phẩm này đã quét đủ " + targetItem.getRequestedQuantity() + " mã IMEI điều chuyển.");
        }

        String imei = req.getSerialNumber().trim();
        if (!ImeiValidator.is15Digits(imei)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_FORMAT", "Mã IMEI phải gồm đúng 15 chữ số.");
        }

        ProductSerial ps = productSerialRepository.findBySerialNumberForUpdate(imei)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "SERIAL_NOT_FOUND",
                        "Mã IMEI '" + imei + "' không tồn tại trong kho hệ thống."));

        if (!ps.getSku().getId().equals(targetItem.getSku().getId())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "SERIAL_SKU_MISMATCH",
                    "Mã IMEI '" + imei + "' không thuộc biến thể SKU '" + targetItem.getSku().getSkuCode() + "'.");
        }
        if (!"IN_STOCK".equals(ps.getStatus()) || !t.getFromStore().getId().equals(ps.getCurrentStoreId())) {
            throw new AppException(HttpStatus.CONFLICT, "SERIAL_NOT_AVAILABLE_AT_SOURCE",
                    "Mã IMEI '" + imei + "' hiện không ở trạng thái IN_STOCK tại kho xuất " + t.getFromStore().getName() + ".");
        }

        ps.setStatus("IN_TRANSIT");
        productSerialRepository.save(ps);

        stockTransferSerialRepository.save(StockTransferSerial.builder()
                .stockTransferItemId(targetItem.getId())
                .serial(ps)
                .scannedOutBy(actor.getId())
                .isReceivedVerified(false)
                .build());

        targetItem.setShippedQuantity(scanned.size() + 1);
        stockTransferItemRepository.save(targetItem);

        return mapTransferToDto(t);
    }

    /**
     * CN 38 Bước 3-4: Xác nhận xuất kho vận chuyển sang Showroom B (IN_TRANSIT).
     */
    @Transactional
    public StockTransferDto dispatchTransferFromSourceStore(User actor, Long transferId) {
        StockTransfer t = stockTransferRepository.findByIdForUpdate(transferId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy phiếu điều chuyển #" + transferId));
        storeScopeGuard.assertCanAccessStore(actor, t.getFromStore().getId());

        if (!"TRANSFER_HOLD".equals(t.getStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "INVALID_TRANSFER_STATUS",
                    "Chỉ phiếu đang ở trạng thái Giữ tồn điều chuyển (TRANSFER_HOLD) mới được xác nhận xuất đi.");
        }

        List<StockTransferItem> items = stockTransferItemRepository.findByStockTransferIdWithSku(transferId);
        List<Long> itemIds = items.stream().map(StockTransferItem::getId).toList();
        Map<Long, Long> serialCountByItem = itemIds.isEmpty()
                ? Map.of()
                : stockTransferSerialRepository.findByStockTransferItemIdInWithSerial(itemIds).stream()
                        .collect(Collectors.groupingBy(StockTransferSerial::getStockTransferItemId, Collectors.counting()));

        for (StockTransferItem item : items) {
            if (Boolean.TRUE.equals(item.getSku().getProduct().getRequiresSerial())) {
                long count = serialCountByItem.getOrDefault(item.getId(), 0L);
                if (count != item.getRequestedQuantity()) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "INCOMPLETE_TRANSFER_IMEI_SCAN",
                            "Sản phẩm '" + item.getSku().getProduct().getName() + "' yêu cầu quét đủ "
                                    + item.getRequestedQuantity() + " mã IMEI xuất đi (đã quét " + count + ").");
                }
            } else {
                item.setShippedQuantity(item.getRequestedQuantity());
                stockTransferItemRepository.save(item);
            }
        }

        t.setStatus("IN_TRANSIT");
        t.setShippedByUserId(actor.getId());
        t.setShippedAt(Instant.now());
        stockTransferRepository.save(t);
        return mapTransferToDto(t);
    }

    /**
     * CN 38 Bước 5-6: Showroom B đối soát đủ 100% N mã IMEI thực nhận -> Hoàn tất điều chuyển (COMPLETED).
     */
    @Transactional
    public StockTransferDto receiveAndCompleteAtDestinationStore(
            User actor,
            Long transferId,
            ReceiveTransferRequest req
    ) {
        StockTransfer t = stockTransferRepository.findByIdForUpdate(transferId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy phiếu điều chuyển #" + transferId));
        storeScopeGuard.assertCanAccessStore(actor, t.getToStore().getId());

        if (!"IN_TRANSIT".equals(t.getStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "TRANSFER_NOT_IN_TRANSIT",
                    "Chỉ các phiếu điều chuyển đang trên đường vận chuyển (IN_TRANSIT) mới được xác nhận nhập kho đến.");
        }

        List<StockTransferItem> items = stockTransferItemRepository.findByStockTransferIdWithSku(transferId);
        List<Long> itemIds = items.stream().map(StockTransferItem::getId).toList();
        List<StockTransferSerial> outboundSerials = itemIds.isEmpty()
                ? List.of()
                : stockTransferSerialRepository.findByStockTransferItemIdInWithSerial(itemIds);

        Set<String> expectedImeis = outboundSerials.stream()
                .map(sts -> sts.getSerial().getSerialNumber())
                .collect(Collectors.toSet());

        if (!expectedImeis.isEmpty()) {
            Set<String> scannedInSet = req != null && req.getScannedImeis() != null
                    ? req.getScannedImeis().stream()
                        .filter(Objects::nonNull)
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .collect(Collectors.toSet())
                    : Set.of();

            if (!expectedImeis.equals(scannedInSet)) {
                throw new AppException(HttpStatus.BAD_REQUEST, "TRANSFER_RECEIVE_IMEI_MISMATCH",
                        "Đối soát nhập điều chuyển chưa khớp 100%: Danh sách IMEI quét nhận (" + scannedInSet.size()
                                + " mã) không trùng khớp với danh sách IMEI trên phiếu xuất (" + expectedImeis.size() + " mã).");
            }
        }

        Instant now = Instant.now();
        // Khóa tồn kho 2 chi nhánh theo thứ tự storeId ASC chống Deadlock
        List<Long> sortedSkuIds = items.stream().map(i -> i.getSku().getId()).sorted().toList();
        Long firstStoreId = Math.min(t.getFromStore().getId(), t.getToStore().getId());
        Long secondStoreId = Math.max(t.getFromStore().getId(), t.getToStore().getId());
        storeInventoryRepository.findByStoreIdAndSkuIdInForUpdate(firstStoreId, sortedSkuIds);
        storeInventoryRepository.findByStoreIdAndSkuIdInForUpdate(secondStoreId, sortedSkuIds);

        Map<Long, StoreInventory> fromInvMap = storeInventoryRepository
                .findByStoreIdAndSkuIdInForUpdate(t.getFromStore().getId(), sortedSkuIds)
                .stream()
                .collect(Collectors.toMap(si -> si.getSku().getId(), si -> si));
        Map<Long, StoreInventory> toInvMap = storeInventoryRepository
                .findByStoreIdAndSkuIdInForUpdate(t.getToStore().getId(), sortedSkuIds)
                .stream()
                .collect(Collectors.toMap(si -> si.getSku().getId(), si -> si));

        for (StockTransferItem item : items) {
            int qty = item.getShippedQuantity();
            StoreInventory srcInv = fromInvMap.get(item.getSku().getId());
            if (srcInv == null || srcInv.getQuantity() < qty || srcInv.getReservedQuantity() < qty || srcInv.getTransferHoldQuantity() < qty) {
                throw new AppException(HttpStatus.CONFLICT, "SOURCE_INVENTORY_INCONSISTENT",
                        "Dữ liệu tồn kho giữ chỗ tại chi nhánh xuất không nhất quán.");
            }
            int nextSrcQty = srcInv.getQuantity() - qty;
            int nextSrcRes = srcInv.getReservedQuantity() - qty;
            int nextSrcHold = srcInv.getTransferHoldQuantity() - qty;
            srcInv.setQuantity(nextSrcQty);
            srcInv.setReservedQuantity(nextSrcRes);
            srcInv.setTransferHoldQuantity(nextSrcHold);
            storeInventoryRepository.save(srcInv);

            inventoryTransactionRepository.save(InventoryTransaction.builder()
                    .store(t.getFromStore())
                    .sku(item.getSku())
                    .transactionType("TRANSFER_SHIP_OUT")
                    .quantityChange(-qty)
                    .reservedChange(-qty)
                    .transferHoldChange(-qty)
                    .quantityAfter(nextSrcQty)
                    .reservedAfter(nextSrcRes)
                    .referenceType("STOCK_TRANSFER")
                    .referenceId(t.getId())
                    .performedByUserId(actor.getId())
                    .note("Tất toán xuất điều chuyển " + t.getTransferCode() + " sang " + t.getToStore().getCode())
                    .build());

            StoreInventory dstInv = toInvMap.get(item.getSku().getId());
            if (dstInv == null) {
                dstInv = StoreInventory.builder()
                        .store(t.getToStore())
                        .sku(item.getSku())
                        .quantity(0)
                        .reservedQuantity(0)
                        .transferHoldQuantity(0)
                        .build();
            }
            int nextDstQty = dstInv.getQuantity() + qty;
            dstInv.setQuantity(nextDstQty);
            storeInventoryRepository.save(dstInv);

            inventoryTransactionRepository.save(InventoryTransaction.builder()
                    .store(t.getToStore())
                    .sku(item.getSku())
                    .transactionType("TRANSFER_RECEIVE_IN")
                    .quantityChange(qty)
                    .reservedChange(0)
                    .transferHoldChange(0)
                    .quantityAfter(nextDstQty)
                    .reservedAfter(dstInv.getReservedQuantity())
                    .referenceType("STOCK_TRANSFER")
                    .referenceId(t.getId())
                    .performedByUserId(actor.getId())
                    .note("Nhận điều chuyển kho " + t.getTransferCode() + " từ " + t.getFromStore().getCode())
                    .build());

            item.setReceivedQuantity(qty);
            stockTransferItemRepository.save(item);
        }

        // Cập nhật toàn bộ N mã IMEI về trạng thái IN_STOCK tại Showroom nhận (B)
        if (!outboundSerials.isEmpty()) {
            List<ProductSerial> lockedSerials = productSerialRepository.findBySerialNumberInForUpdate(expectedImeis);
            for (ProductSerial ps : lockedSerials) {
                ps.setCurrentStoreId(t.getToStore().getId());
                ps.setStatus("IN_STOCK");
                productSerialRepository.save(ps);
            }
            for (StockTransferSerial sts : outboundSerials) {
                sts.setScannedInBy(actor.getId());
                sts.setScannedInAt(now);
                sts.setIsReceivedVerified(true);
                stockTransferSerialRepository.save(sts);
            }
        }

        t.setStatus("COMPLETED");
        t.setReceivedByUserId(actor.getId());
        t.setReceivedAt(now);
        if (req != null && req.getNote() != null && !req.getNote().isBlank()) {
            t.setNote((t.getNote() != null ? t.getNote() + " | " : "") + req.getNote().trim());
        }
        stockTransferRepository.save(t);
        return mapTransferToDto(t);
    }

    @Transactional
    public StockTransferDto cancelTransfer(User actor, Long transferId, String reason) {
        StockTransfer t = stockTransferRepository.findByIdForUpdate(transferId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy phiếu điều chuyển #" + transferId));
        storeScopeGuard.assertCanAccessStore(actor, t.getFromStore().getId());

        if (!"PENDING".equals(t.getStatus()) && !"TRANSFER_HOLD".equals(t.getStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "CANNOT_CANCEL_TRANSFER",
                    "Không thể hủy phiếu điều chuyển đã xuất kho vận chuyển hoặc đã hoàn tất.");
        }

        if ("TRANSFER_HOLD".equals(t.getStatus())) {
            List<StockTransferItem> items = stockTransferItemRepository.findByStockTransferIdWithSku(transferId);
            List<Long> itemIds = items.stream().map(StockTransferItem::getId).toList();
            List<StockTransferSerial> scannedSerials = itemIds.isEmpty()
                    ? List.of()
                    : stockTransferSerialRepository.findByStockTransferItemIdInWithSerial(itemIds);

            if (!scannedSerials.isEmpty()) {
                List<String> nums = scannedSerials.stream().map(s -> s.getSerial().getSerialNumber()).toList();
                for (ProductSerial ps : productSerialRepository.findBySerialNumberInForUpdate(nums)) {
                    ps.setStatus("IN_STOCK");
                    ps.setCurrentStoreId(t.getFromStore().getId());
                    productSerialRepository.save(ps);
                }
                stockTransferSerialRepository.deleteAll(scannedSerials);
            }

            List<Long> sortedSkus = items.stream().map(i -> i.getSku().getId()).sorted().toList();
            Map<Long, StoreInventory> lockedInv = storeInventoryRepository
                    .findByStoreIdAndSkuIdInForUpdate(t.getFromStore().getId(), sortedSkus)
                    .stream()
                    .collect(Collectors.toMap(si -> si.getSku().getId(), si -> si));

            for (StockTransferItem item : items) {
                StoreInventory inv = lockedInv.get(item.getSku().getId());
                int qty = item.getRequestedQuantity();
                if (inv != null && inv.getReservedQuantity() >= qty && inv.getTransferHoldQuantity() >= qty) {
                    inv.setReservedQuantity(inv.getReservedQuantity() - qty);
                    inv.setTransferHoldQuantity(inv.getTransferHoldQuantity() - qty);
                    storeInventoryRepository.save(inv);
                }
            }
        }

        t.setStatus("CANCELLED");
        if (reason != null && !reason.isBlank()) {
            t.setNote((t.getNote() != null ? t.getNote() + " | Hủy: " : "Hủy: ") + reason.trim());
        }
        stockTransferRepository.save(t);
        return mapTransferToDto(t);
    }

    @Transactional(readOnly = true)
    public String renderPrintableTransferNoteHtml(Long transferId) {
        StockTransfer t = stockTransferRepository.findByIdWithStores(transferId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy phiếu điều chuyển #" + transferId));
        StockTransferDto dto = mapTransferToDto(t);

        StringBuilder rows = new StringBuilder();
        int idx = 1;
        for (TransferItemDto item : dto.getItems()) {
            String imeis = item.getSerials().isEmpty()
                    ? "—"
                    : item.getSerials().stream().map(TransferSerialDto::getSerialNumber).collect(Collectors.joining(", "));
            rows.append("<tr>")
                    .append("<td style='text-align:center'>").append(idx++).append("</td>")
                    .append("<td>").append(TextFormatUtils.escapeHtml(item.getProductName()))
                    .append(" - ").append(TextFormatUtils.escapeHtml(item.getSkuName()))
                    .append("<br/><small>Mã SKU: ").append(TextFormatUtils.escapeHtml(item.getSkuCode())).append("</small></td>")
                    .append("<td style='text-align:center;font-weight:bold'>").append(item.getRequestedQuantity()).append("</td>")
                    .append("<td style='font-family:monospace;font-size:12px'>").append(TextFormatUtils.escapeHtml(imeis)).append("</td>")
                    .append("</tr>");
        }

        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8"/>
                  <title>Phiếu Điều chuyển Kho %s</title>
                  <style>
                    body { font-family: Arial, sans-serif; margin: 24px; color: #0f172a; }
                    .sheet { max-width: 820px; margin: 0 auto; border: 1px solid #94a3b8; padding: 24px; }
                    h1 { text-align: center; font-size: 20px; margin: 0 0 8px; }
                    table { width: 100%%; border-collapse: collapse; margin-top: 14px; font-size: 13px; }
                    th, td { border: 1px solid #cbd5e1; padding: 8px; }
                    th { background: #f1f5f9; }
                    @media print { .no-print { display: none; } }
                  </style>
                </head>
                <body>
                  <div class="no-print" style="max-width:820px;margin:0 auto 12px">
                    <button onclick="window.print()" style="padding:8px 16px;background:#0f172a;color:#fff;border:none;border-radius:6px;cursor:pointer">In Phiếu Điều Chuyển</button>
                  </div>
                  <div class="sheet">
                    <h1>PHIẾU XUẤT ĐIỀU CHUYỂN KHO NỘI BỘ</h1>
                    <p style="text-align:center;margin:0 0 16px">Mã phiếu: <b>%s</b> &nbsp;|&nbsp; Trạng thái: <b>%s</b></p>
                    <p><b>Kho xuất (Showroom A):</b> %s — %s</p>
                    <p><b>Kho nhận (Showroom B):</b> %s — %s</p>
                    <table>
                      <thead>
                        <tr><th>STT</th><th>Sản phẩm / Biến thể SKU</th><th>Số lượng</th><th>Danh sách mã IMEI điều chuyển</th></tr>
                      </thead>
                      <tbody>%s</tbody>
                    </table>
                    <div style="display:flex;justify-content:space-between;margin-top:36px;text-align:center;font-size:13px">
                      <div><b>Thủ kho Chi nhánh Xuất</b><br/><br/><br/>(Ký, ghi rõ họ tên)</div>
                      <div><b>Nhân viên Vận chuyển</b><br/><br/><br/>(Ký, ghi rõ họ tên)</div>
                      <div><b>Thủ kho Chi nhánh Nhận</b><br/><br/><br/>(Ký, ghi rõ họ tên)</div>
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(
                TextFormatUtils.escapeHtml(dto.getTransferCode()),
                TextFormatUtils.escapeHtml(dto.getTransferCode()),
                TextFormatUtils.escapeHtml(dto.getStatus()),
                TextFormatUtils.escapeHtml(dto.getFromStoreName()),
                TextFormatUtils.escapeHtml(dto.getFromStoreAddress()),
                TextFormatUtils.escapeHtml(dto.getToStoreName()),
                TextFormatUtils.escapeHtml(dto.getToStoreAddress()),
                rows
        );
    }

    private void assertCanViewTransfer(User actor, StockTransfer t) {
        if (actor.getRole() == Role.STAFF) {
            Long staffStore = storeScopeGuard.requireTargetStoreId(actor, null);
            if (!staffStore.equals(t.getFromStore().getId()) && !staffStore.equals(t.getToStore().getId())) {
                throw new AppException(HttpStatus.FORBIDDEN,
                        "Bạn không có quyền truy cập phiếu điều chuyển của chi nhánh khác.");
            }
        }
    }

    private StockTransferDto mapTransferToDto(StockTransfer t) {
        List<StockTransferItem> items = stockTransferItemRepository.findByStockTransferIdWithSku(t.getId());
        List<Long> itemIds = items.stream().map(StockTransferItem::getId).toList();
        Map<Long, List<StockTransferSerial>> serialsByItem = itemIds.isEmpty()
                ? Map.of()
                : stockTransferSerialRepository.findByStockTransferItemIdInWithSerial(itemIds).stream()
                        .collect(Collectors.groupingBy(StockTransferSerial::getStockTransferItemId));

        List<TransferItemDto> itemDtos = items.stream().map(i -> TransferItemDto.builder()
                .id(i.getId())
                .skuId(i.getSku().getId())
                .skuCode(i.getSku().getSkuCode())
                .productName(i.getSku().getProduct().getName())
                .skuName(i.getSku().getName())
                .requiresSerial(i.getSku().getProduct().getRequiresSerial())
                .requestedQuantity(i.getRequestedQuantity())
                .shippedQuantity(i.getShippedQuantity())
                .receivedQuantity(i.getReceivedQuantity())
                .serials(serialsByItem.getOrDefault(i.getId(), List.of()).stream()
                        .map(s -> TransferSerialDto.builder()
                                .id(s.getId())
                                .serialId(s.getSerial().getId())
                                .serialNumber(s.getSerial().getSerialNumber())
                                .scannedOutAt(s.getScannedOutAt())
                                .scannedInAt(s.getScannedInAt())
                                .isReceivedVerified(s.getIsReceivedVerified())
                                .build())
                        .toList())
                .build()).toList();

        return StockTransferDto.builder()
                .id(t.getId())
                .transferCode(t.getTransferCode())
                .fromStoreId(t.getFromStore().getId())
                .fromStoreCode(t.getFromStore().getCode())
                .fromStoreName(t.getFromStore().getName())
                .fromStoreAddress(t.getFromStore().getAddress())
                .toStoreId(t.getToStore().getId())
                .toStoreCode(t.getToStore().getCode())
                .toStoreName(t.getToStore().getName())
                .toStoreAddress(t.getToStore().getAddress())
                .status(t.getStatus())
                .note(t.getNote())
                .approvedAt(t.getApprovedAt())
                .shippedAt(t.getShippedAt())
                .receivedAt(t.getReceivedAt())
                .createdAt(t.getCreatedAt())
                .items(itemDtos)
                .build();
    }
}
