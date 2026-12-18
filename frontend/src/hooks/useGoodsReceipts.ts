import { useCallback, useEffect, useMemo, useState } from 'react';
import { Product } from '@/types/models';
import {
  ExcelImeiParseResult,
  GoodsReceiptRecord,
  posAndInventoryService,
  SupplierItem,
} from '@/services/posAndInventoryService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { useCatalogStore } from '@/store/useCatalogStore';

export interface DraftReceiptLine {
  skuId: number;
  skuCode: string;
  label: string;
  requiresSerial: boolean;
  quantity: number;
  unitCost: number;
  imeis: string[];
  scanInput: string;
}

export interface CatalogSkuOption {
  skuId: number;
  skuCode: string;
  requiresSerial: boolean;
  defaultCost: number;
  label: string;
}

export interface UseGoodsReceiptsOptions {
  products: Product[];
  lockedStoreId?: number;
  defaultStoreId?: number;
}

export function useGoodsReceipts({
  products,
  lockedStoreId,
  defaultStoreId,
}: UseGoodsReceiptsOptions) {
  const showToast = useUiStore((s) => s.showToast);
  const fetchCatalog = useCatalogStore((s) => s.fetchCatalog);

  const [storeFilter, setStoreFilter] = useState<number | undefined>(lockedStoreId);
  const [receiptStoreId, setReceiptStoreId] = useState<number>(
    lockedStoreId || defaultStoreId || 1
  );
  const [suppliers, setSuppliers] = useState<SupplierItem[]>([]);
  const [receipts, setReceipts] = useState<GoodsReceiptRecord[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  const [supplierId, setSupplierId] = useState<number>(0);
  const [receiptNote, setReceiptNote] = useState('');
  const [draftLines, setDraftLines] = useState<DraftReceiptLine[]>([]);
  const [excelReport, setExcelReport] = useState<ExcelImeiParseResult | null>(null);
  const [submitBusy, setSubmitBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const [selectedReceipt, setSelectedReceipt] = useState<GoodsReceiptRecord | null>(null);

  const allSkus: CatalogSkuOption[] = useMemo(
    () =>
      products.flatMap((p) =>
        p.skus.map((s) => ({
          skuId: s.id,
          skuCode: s.skuCode,
          requiresSerial: p.requiresSerial,
          defaultCost: Math.round(s.salePrice * 0.85),
          label: `${p.name} — ${s.name} (${s.skuCode})`,
        }))
      ),
    [products]
  );

  useEffect(() => {
    if (lockedStoreId !== undefined) {
      setStoreFilter(lockedStoreId);
      setReceiptStoreId(lockedStoreId);
    } else if (defaultStoreId && !receiptStoreId) {
      setReceiptStoreId(defaultStoreId);
    }
  }, [lockedStoreId, defaultStoreId, receiptStoreId]);

  const loadData = useCallback(async () => {
    setIsLoading(true);
    setLoadError(null);
    try {
      const [sups, recs] = await Promise.all([
        posAndInventoryService.getSuppliers(),
        posAndInventoryService.getGoodsReceipts(
          lockedStoreId !== undefined ? lockedStoreId : storeFilter
        ),
      ]);
      setSuppliers(sups);
      setSupplierId((prev) => (prev ? prev : sups[0]?.id || 0));
      setReceipts(recs);
    } catch (err) {
      setLoadError(getApiErrorMessage(err, 'Không thể tải danh sách phiếu nhập kho.'));
    } finally {
      setIsLoading(false);
    }
  }, [lockedStoreId, storeFilter]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const addDraftLine = useCallback(
    (skuId: number) => {
      const found = allSkus.find((s) => s.skuId === skuId);
      if (!found) return;
      if (draftLines.some((l) => l.skuId === found.skuId)) {
        showToast('Sản phẩm này đã có trong phiếu nhập.', 'info');
        return;
      }
      setDraftLines((prev) => [
        ...prev,
        {
          skuId: found.skuId,
          skuCode: found.skuCode,
          label: found.label,
          requiresSerial: found.requiresSerial,
          quantity: found.requiresSerial ? 1 : 10,
          unitCost: found.defaultCost,
          imeis: [],
          scanInput: '',
        },
      ]);
      setFormError(null);
    },
    [allSkus, draftLines, showToast]
  );

  const removeDraftLine = useCallback((skuId: number) => {
    setDraftLines((prev) => prev.filter((l) => l.skuId !== skuId));
  }, []);

  const updateDraftLine = useCallback(
    (skuId: number, patch: Partial<DraftReceiptLine>) => {
      setDraftLines((prev) =>
        prev.map((l) => (l.skuId === skuId ? { ...l, ...patch } : l))
      );
    },
    []
  );

  const scanImeiIntoLine = useCallback((skuId: number) => {
    setDraftLines((prev) =>
      prev.map((line) => {
        if (line.skuId !== skuId) return line;
        const clean = line.scanInput.trim().replace(/\s+/g, '');
        if (!/^[0-9]{15}$/.test(clean)) {
          setFormError('Mã IMEI phải gồm đúng 15 chữ số.');
          return line;
        }
        if (line.imeis.includes(clean)) {
          setFormError(`Mã IMEI ${clean} đã có trong danh sách nhập của sản phẩm này.`);
          return line;
        }
        setFormError(null);
        const nextImeis = [...line.imeis, clean];
        return {
          ...line,
          imeis: nextImeis,
          quantity: Math.max(line.quantity, nextImeis.length),
          scanInput: '',
        };
      })
    );
  }, []);

  const removeImeiFromLine = useCallback((skuId: number, imei: string) => {
    setDraftLines((prev) =>
      prev.map((line) => {
        if (line.skuId !== skuId) return line;
        const nextImeis = line.imeis.filter((x) => x !== imei);
        return {
          ...line,
          imeis: nextImeis,
          quantity: Math.max(1, nextImeis.length),
        };
      })
    );
  }, []);

  const downloadTemplate = useCallback(async () => {
    try {
      await posAndInventoryService.downloadImeiExcelTemplate();
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải tệp mẫu nhập IMEI.'), 'warning');
    }
  }, [showToast]);

  const uploadImeiFile = useCallback(
    async (file: File) => {
      setFormError(null);
      try {
        const parsed = await posAndInventoryService.parseImeiExcel(file);
        setExcelReport(parsed);

        setDraftLines((prev) => {
          const next = [...prev];
          const bySku = parsed.validImeisBySkuCode || {};
          const matchedKeys = Object.keys(bySku).filter((k) => k !== '_UNSPECIFIED_');

          if (matchedKeys.length > 0) {
            for (const code of matchedKeys) {
              const imeisForCode = bySku[code] || [];
              const existingIdx = next.findIndex(
                (l) => l.skuCode.toUpperCase() === code.toUpperCase()
              );
              if (existingIdx >= 0) {
                const merged = Array.from(
                  new Set([...next[existingIdx].imeis, ...imeisForCode])
                );
                next[existingIdx] = {
                  ...next[existingIdx],
                  imeis: merged,
                  quantity: merged.length,
                };
              } else {
                const catalogMatch = allSkus.find(
                  (s) => s.skuCode.toUpperCase() === code.toUpperCase()
                );
                if (catalogMatch) {
                  next.push({
                    skuId: catalogMatch.skuId,
                    skuCode: catalogMatch.skuCode,
                    label: catalogMatch.label,
                    requiresSerial: catalogMatch.requiresSerial,
                    quantity: imeisForCode.length,
                    unitCost: catalogMatch.defaultCost,
                    imeis: imeisForCode,
                    scanInput: '',
                  });
                }
              }
            }
          } else if (parsed.validImeis.length > 0 && next.length > 0) {
            const firstSerialIdx = next.findIndex((l) => l.requiresSerial);
            if (firstSerialIdx >= 0) {
              const merged = Array.from(
                new Set([...next[firstSerialIdx].imeis, ...parsed.validImeis])
              );
              next[firstSerialIdx] = {
                ...next[firstSerialIdx],
                imeis: merged,
                quantity: merged.length,
              };
            }
          }
          return next;
        });

        showToast(
          `Đã đọc ${parsed.validImeis.length} mã IMEI hợp lệ từ tệp tải lên.`,
          'success'
        );
      } catch (err) {
        setFormError(getApiErrorMessage(err));
      }
    },
    [allSkus, showToast]
  );

  const createSupplier = useCallback(
    async (payload: {
      code: string;
      name: string;
      taxCode?: string;
      contactPerson?: string;
      phone?: string;
      email?: string;
      address?: string;
    }): Promise<boolean> => {
      try {
        const created = await posAndInventoryService.createSupplier(payload);
        setSuppliers((prev) => [...prev, created]);
        setSupplierId(created.id);
        showToast(`Đã thêm nhà cung cấp "${created.name}".`, 'success');
        return true;
      } catch (err) {
        showToast(getApiErrorMessage(err), 'warning');
        return false;
      }
    },
    [showToast]
  );

  const submitReceipt = useCallback(async (): Promise<boolean> => {
    if (!supplierId) {
      setFormError('Vui lòng chọn nhà cung cấp.');
      return false;
    }
    if (draftLines.length === 0) {
      setFormError('Vui lòng thêm ít nhất một sản phẩm vào phiếu nhập.');
      return false;
    }

    for (const line of draftLines) {
      if (line.requiresSerial && line.imeis.length !== line.quantity) {
        setFormError(
          `Sản phẩm "${line.label}" yêu cầu nhập đủ ${line.quantity} mã IMEI (hiện có ${line.imeis.length} mã).`
        );
        return false;
      }
    }

    setSubmitBusy(true);
    setFormError(null);
    try {
      const created = await posAndInventoryService.createGoodsReceipt({
        storeId: lockedStoreId !== undefined ? lockedStoreId : receiptStoreId,
        supplierId,
        note: receiptNote.trim() || undefined,
        items: draftLines.map((l) => ({
          skuId: l.skuId,
          quantity: l.quantity,
          unitCost: l.unitCost,
          imeis: l.requiresSerial ? l.imeis : undefined,
        })),
      });

      setDraftLines([]);
      setReceiptNote('');
      setExcelReport(null);
      setSelectedReceipt(created);
      showToast(`Đã tạo phiếu nhập kho ${created.receiptCode} thành công.`, 'success');
      loadData();
      fetchCatalog(true);
      return true;
    } catch (err) {
      setFormError(getApiErrorMessage(err));
      return false;
    } finally {
      setSubmitBusy(false);
    }
  }, [
    supplierId,
    draftLines,
    lockedStoreId,
    receiptStoreId,
    receiptNote,
    showToast,
    loadData,
    fetchCatalog,
  ]);

  return {
    allSkus,
    storeFilter,
    setStoreFilter,
    receiptStoreId,
    setReceiptStoreId,
    suppliers,
    receipts,
    isLoading,
    loadError,
    loadData,
    supplierId,
    setSupplierId,
    receiptNote,
    setReceiptNote,
    draftLines,
    addDraftLine,
    removeDraftLine,
    updateDraftLine,
    scanImeiIntoLine,
    removeImeiFromLine,
    excelReport,
    setExcelReport,
    downloadTemplate,
    uploadImeiFile,
    createSupplier,
    submitBusy,
    formError,
    setFormError,
    submitReceipt,
    selectedReceipt,
    setSelectedReceipt,
  };
}
