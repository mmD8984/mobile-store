import { useCallback, useEffect, useState } from 'react';
import { StoreInventory } from '@/types/models';
import {
  InventoryTransactionRecord,
  posAndInventoryService,
} from '@/services/posAndInventoryService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { useCatalogStore } from '@/store/useCatalogStore';

export interface UseInventoryDataOptions {
  lockedStoreId?: number;
}

export function useInventoryData({ lockedStoreId }: UseInventoryDataOptions = {}) {
  const showToast = useUiStore((s) => s.showToast);
  const fetchCatalog = useCatalogStore((s) => s.fetchCatalog);

  const [storeFilter, setStoreFilter] = useState<number | undefined>(lockedStoreId);
  const [productTypeFilter, setProductTypeFilter] = useState<string>('ALL');
  const [stockStatusFilter, setStockStatusFilter] = useState<string>('ALL');
  const [keyword, setKeyword] = useState('');

  const [stocks, setStocks] = useState<StoreInventory[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  const [viewingSerialRow, setViewingSerialRow] = useState<StoreInventory | null>(null);
  const [rowSerials, setRowSerials] = useState<string[]>([]);
  const [loadingSerials, setLoadingSerials] = useState(false);

  const [transactions, setTransactions] = useState<InventoryTransactionRecord[]>([]);
  const [loadingLedger, setLoadingLedger] = useState(false);
  const [ledgerModalOpen, setLedgerModalOpen] = useState(false);
  const [ledgerSkuFilter, setLedgerSkuFilter] = useState<StoreInventory | null>(null);

  const [adjustingRow, setAdjustingRow] = useState<StoreInventory | null>(null);
  const [adjustBusy, setAdjustBusy] = useState(false);
  const [adjustError, setAdjustError] = useState<string | null>(null);

  useEffect(() => {
    if (lockedStoreId !== undefined) {
      setStoreFilter(lockedStoreId);
    }
  }, [lockedStoreId]);

  const loadStocks = useCallback(async () => {
    setIsLoading(true);
    setLoadError(null);
    try {
      const data = await posAndInventoryService.getStocks({
        storeId: lockedStoreId !== undefined ? lockedStoreId : storeFilter,
        productType: productTypeFilter,
        stockStatus: stockStatusFilter,
        keyword,
      });
      setStocks(data);
    } catch (err) {
      setLoadError(getApiErrorMessage(err, 'Không thể tải dữ liệu tồn kho.'));
    } finally {
      setIsLoading(false);
    }
  }, [lockedStoreId, storeFilter, productTypeFilter, stockStatusFilter, keyword]);

  useEffect(() => {
    loadStocks();
  }, [loadStocks]);

  const openSerialModal = useCallback(
    async (row: StoreInventory) => {
      setViewingSerialRow(row);
      setRowSerials([]);
      setLoadingSerials(true);
      try {
        const list = await posAndInventoryService.getInStockSerials(
          row.skuId,
          row.storeId
        );
        setRowSerials(list);
      } catch (err) {
        showToast(getApiErrorMessage(err, 'Không thể tải danh sách IMEI trong kho.'), 'warning');
      } finally {
        setLoadingSerials(false);
      }
    },
    [showToast]
  );

  const closeSerialModal = useCallback(() => {
    setViewingSerialRow(null);
    setRowSerials([]);
  }, []);

  const openLedgerModal = useCallback(
    async (row?: StoreInventory) => {
      setLedgerSkuFilter(row || null);
      setLedgerModalOpen(true);
      setLoadingLedger(true);
      try {
        const txs = await posAndInventoryService.getTransactions({
          storeId: row?.storeId ?? (lockedStoreId !== undefined ? lockedStoreId : storeFilter),
          skuId: row?.skuId,
        });
        setTransactions(txs);
      } catch (err) {
        showToast(getApiErrorMessage(err, 'Không thể tải lịch sử biến động kho.'), 'warning');
      } finally {
        setLoadingLedger(false);
      }
    },
    [lockedStoreId, storeFilter, showToast]
  );

  const closeLedgerModal = useCallback(() => {
    setLedgerModalOpen(false);
    setLedgerSkuFilter(null);
  }, []);

  const openAdjustModal = useCallback((row: StoreInventory) => {
    setAdjustingRow(row);
    setAdjustError(null);
  }, []);

  const closeAdjustModal = useCallback(() => {
    setAdjustingRow(null);
    setAdjustError(null);
  }, []);

  const submitStocktake = useCallback(
    async (payload: {
      newQuantity: number;
      reason: string;
      addedImeisText?: string;
      removedImeisText?: string;
    }): Promise<boolean> => {
      if (!adjustingRow) return false;
      setAdjustBusy(true);
      setAdjustError(null);
      try {
        const added = (payload.addedImeisText || '')
          .split(/[\s,;]+/)
          .map((x) => x.trim())
          .filter(Boolean);
        const removed = (payload.removedImeisText || '')
          .split(/[\s,;]+/)
          .map((x) => x.trim())
          .filter(Boolean);

        await posAndInventoryService.adjustStocktake({
          storeId: adjustingRow.storeId,
          skuId: adjustingRow.skuId,
          newQuantity: payload.newQuantity,
          reason: payload.reason.trim(),
          addedImeis: added.length > 0 ? added : undefined,
          removedImeis: removed.length > 0 ? removed : undefined,
        });

        setAdjustingRow(null);
        showToast('Đã cập nhật số lượng kiểm kê tồn kho.', 'success');
        loadStocks();
        fetchCatalog(true);
        return true;
      } catch (err) {
        setAdjustError(getApiErrorMessage(err));
        return false;
      } finally {
        setAdjustBusy(false);
      }
    },
    [adjustingRow, showToast, loadStocks, fetchCatalog]
  );

  return {
    storeFilter,
    setStoreFilter,
    productTypeFilter,
    setProductTypeFilter,
    stockStatusFilter,
    setStockStatusFilter,
    keyword,
    setKeyword,
    stocks,
    isLoading,
    loadError,
    loadStocks,
    viewingSerialRow,
    rowSerials,
    loadingSerials,
    openSerialModal,
    closeSerialModal,
    transactions,
    loadingLedger,
    ledgerModalOpen,
    ledgerSkuFilter,
    openLedgerModal,
    closeLedgerModal,
    adjustingRow,
    adjustBusy,
    adjustError,
    openAdjustModal,
    closeAdjustModal,
    submitStocktake,
  };
}
