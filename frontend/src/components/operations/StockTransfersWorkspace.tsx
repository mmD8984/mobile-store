import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  ArrowLeftRight,
  Barcode,
  CheckCircle2,
  Eye,
  Lock,
  Plus,
  Printer,
  Send,
  Sparkles,
  Trash2,
  XCircle,
} from 'lucide-react';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import { getApiErrorMessage } from '@/services/apiClient';
import {
  enterpriseOpsService,
  StockTransferRecord,
} from '@/services/enterpriseOpsService';
import { posAndInventoryService } from '@/services/posAndInventoryService';
import { Button } from '@/components/ui/Button';
import { Modal } from '@/components/ui/Modal';
import { LoadingState } from '@/components/ui/StateViews';
import { formatDateTimeVi } from '@/utils/formatters';

interface StockTransfersWorkspaceProps {
  lockedStoreId?: number;
  isAdminMode?: boolean;
}

const STATUS_LABELS: Record<string, string> = {
  PENDING: 'Chờ kho xuất tiếp nhận',
  TRANSFER_HOLD: 'Đã giữ hàng — Chờ quét IMEI xuất',
  IN_TRANSIT: 'Đang vận chuyển liên chi nhánh',
  COMPLETED: 'Đã nhận kho hoàn tất',
  CANCELLED: 'Đã hủy phiếu',
};

export const StockTransfersWorkspace: React.FC<StockTransfersWorkspaceProps> = ({
  lockedStoreId,
  isAdminMode = false,
}) => {
  const { stores, products, fetchCatalog } = useCatalogStore();
  const showToast = useUiStore((s) => s.showToast);

  const [transfers, setTransfers] = useState<StockTransferRecord[]>([]);
  const [statusFilter, setStatusFilter] = useState<string>('ALL');
  const [loading, setLoading] = useState(true);

  // Create modal
  const [createOpen, setCreateOpen] = useState(false);
  const [fromStoreId, setFromStoreId] = useState<number>(lockedStoreId || 1);
  const [toStoreId, setToStoreId] = useState<number>(2);
  const [note, setNote] = useState('');
  const [draftLines, setDraftLines] = useState<Array<{ skuId: number; quantity: number }>>([]);
  const [pickedSkuId, setPickedSkuId] = useState<number>(0);
  const [pickedQty, setPickedQty] = useState<number>(1);
  const [submitting, setSubmitting] = useState(false);

  // Detail modal
  const [selected, setSelected] = useState<StockTransferRecord | null>(null);
  const [scanOutInputs, setScanOutInputs] = useState<Record<number, string>>({});
  const [inStockHints, setInStockHints] = useState<Record<number, string[]>>({});
  const [receiveScannedImeis, setReceiveScannedImeis] = useState<string[]>([]);
  const [receiveImeiInput, setReceiveImeiInput] = useState('');
  const [actionBusy, setActionBusy] = useState(false);

  useEffect(() => {
    if (stores.length === 0 || products.length === 0) {
      fetchCatalog();
    }
  }, [stores.length, products.length, fetchCatalog]);

  const allSkus = useMemo(
    () =>
      products.flatMap((p) =>
        p.skus.map((s) => ({
          skuId: s.id,
          label: `${p.name} — ${s.name} (${s.skuCode})`,
          requiresSerial: p.requiresSerial,
        }))
      ),
    [products]
  );

  useEffect(() => {
    if (allSkus.length > 0 && !pickedSkuId) {
      setPickedSkuId(allSkus[0].skuId);
    }
  }, [allSkus, pickedSkuId]);

  const loadTransfers = useCallback(async () => {
    setLoading(true);
    try {
      const list = await enterpriseOpsService.listTransfers({
        storeId: lockedStoreId,
        status: statusFilter,
      });
      setTransfers(list);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải danh sách điều chuyển kho.'), 'warning');
    } finally {
      setLoading(false);
    }
  }, [lockedStoreId, statusFilter, showToast]);

  useEffect(() => {
    loadTransfers();
  }, [loadTransfers]);

  const handleOpenDetail = async (id: number) => {
    try {
      const full = await enterpriseOpsService.getTransferDetail(id);
      setSelected(full);
      setReceiveScannedImeis([]);
      setReceiveImeiInput('');
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    }
  };

  const handleCreateTransfer = async (e: React.FormEvent) => {
    e.preventDefault();
    if (fromStoreId === toStoreId) {
      showToast('Chi nhánh xuất và chi nhánh nhận phải khác nhau.', 'warning');
      return;
    }
    if (draftLines.length === 0) {
      showToast('Vui lòng thêm ít nhất 1 biến thể sản phẩm cần điều chuyển.', 'warning');
      return;
    }
    setSubmitting(true);
    try {
      const created = await enterpriseOpsService.createTransfer({
        fromStoreId,
        toStoreId,
        items: draftLines,
        note: note.trim() || undefined,
      });
      showToast(`Đã tạo phiếu điều chuyển ${created.transferCode}!`, 'success');
      setCreateOpen(false);
      setDraftLines([]);
      setNote('');
      await loadTransfers();
      setSelected(created);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tạo phiếu điều chuyển.'), 'warning');
    } finally {
      setSubmitting(false);
    }
  };

  const handleHold = async () => {
    if (!selected) return;
    setActionBusy(true);
    try {
      const updated = await enterpriseOpsService.holdTransferStock(selected.id);
      setSelected(updated);
      showToast('Đã khóa giữ tồn kho xuất điều chuyển.', 'success');
      loadTransfers();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setActionBusy(false);
    }
  };

  const handleLoadHints = async (skuId: number, storeId: number) => {
    try {
      const list = await posAndInventoryService.getInStockSerials(skuId, storeId);
      setInStockHints((prev) => ({ ...prev, [skuId]: list.slice(0, 10) }));
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    }
  };

  const handleScanOut = async (itemId: number, imeiOverride?: string) => {
    if (!selected) return;
    const imei = (imeiOverride ?? scanOutInputs[itemId] ?? '').trim();
    if (!imei) return;
    setActionBusy(true);
    try {
      const updated = await enterpriseOpsService.scanOutTransferSerial(
        selected.id,
        itemId,
        imei
      );
      setSelected(updated);
      setScanOutInputs((prev) => ({ ...prev, [itemId]: '' }));
      showToast(`Đã quét xuất IMEI ${imei}.`, 'success');
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setActionBusy(false);
    }
  };

  const handleDispatch = async () => {
    if (!selected) return;
    setActionBusy(true);
    try {
      const updated = await enterpriseOpsService.dispatchTransfer(selected.id);
      setSelected(updated);
      showToast('Đã xác nhận xuất kho bàn giao vận chuyển nội bộ!', 'success');
      loadTransfers();
      fetchCatalog(true);
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setActionBusy(false);
    }
  };

  const handleReceive = async () => {
    if (!selected) return;
    setActionBusy(true);
    try {
      const updated = await enterpriseOpsService.receiveTransfer(selected.id, {
        scannedImeis: receiveScannedImeis,
        note: 'Kho nhận đã kiểm đếm đủ số lượng và quét xác thực 100% mã IMEI',
      });
      setSelected(updated);
      showToast('Đã đối soát nhận kho hoàn tất!', 'success');
      loadTransfers();
      fetchCatalog(true);
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setActionBusy(false);
    }
  };

  const handleCancel = async () => {
    if (!selected) return;
    const reason = window.prompt('Nhập lý do hủy phiếu điều chuyển:', 'Điều chỉnh kế hoạch tồn kho');
    if (!reason) return;
    setActionBusy(true);
    try {
      const updated = await enterpriseOpsService.cancelTransfer(selected.id, reason);
      setSelected(updated);
      showToast('Đã hủy phiếu điều chuyển và nhả hàng giữ chỗ.', 'info');
      loadTransfers();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setActionBusy(false);
    }
  };

  const canActAsSource =
    selected && (isAdminMode || lockedStoreId === selected.fromStoreId);
  const canActAsDest =
    selected && (isAdminMode || lockedStoreId === selected.toStoreId);

  const expectedSerialsOnTransit = useMemo(() => {
    if (!selected) return [];
    return selected.items.flatMap((it) => it.serials.map((s) => s.serialNumber));
  }, [selected]);

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="m-0 text-title font-bold text-fg flex items-center gap-2">
            <ArrowLeftRight className="w-5 h-5 text-accent-strong" />
            <span>Điều chuyển hàng hóa liên chi nhánh</span>
          </h2>
          <p className="m-0 mt-1 text-caption text-fg-muted">
            Quản lý luồng khóa giữ hàng xuất, quét mã IMEI vận chuyển nội bộ và đối soát nhập kho đích.
          </p>
        </div>

        <Button
          variant="primary"
          leftIcon={<Plus className="w-4 h-4" />}
          onClick={() => {
            if (lockedStoreId) {
              setFromStoreId(lockedStoreId);
              const other = stores.find((s) => s.id !== lockedStoreId);
              if (other) setToStoreId(other.id);
            } else if (stores.length >= 2) {
              setFromStoreId(stores[0].id);
              setToStoreId(stores[1].id);
            }
            setCreateOpen(true);
          }}
        >
          Tạo lệnh điều chuyển mới
        </Button>
      </div>

      {/* Filter */}
      <div className="flex flex-wrap items-center gap-1.5">
        {['ALL', 'PENDING', 'TRANSFER_HOLD', 'IN_TRANSIT', 'COMPLETED', 'CANCELLED'].map(
          (st) => (
            <button
              key={st}
              type="button"
              onClick={() => setStatusFilter(st)}
              className={`h-9 px-3 rounded-xl text-caption font-semibold border cursor-pointer ${
                statusFilter === st
                  ? 'bg-primary text-on-primary border-primary'
                  : 'bg-container text-fg-muted border-line hover:text-fg'
              }`}
            >
              {st === 'ALL' ? 'Tất cả phiếu' : STATUS_LABELS[st] || st}
            </button>
          )
        )}
      </div>

      {loading ? (
        <LoadingState message="Đang tải danh sách phiếu điều chuyển..." rows={3} />
      ) : (
        <div className="rounded-3xl border border-line bg-container overflow-hidden shadow-sm">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-caption">
              <thead>
                <tr className="bg-muted/50 border-b border-line text-fg-muted">
                  <th className="p-3.5 font-bold">Mã phiếu</th>
                  <th className="p-3.5 font-bold">Kho xuất</th>
                  <th className="p-3.5 font-bold">Kho nhận</th>
                  <th className="p-3.5 font-bold">Số dòng SP</th>
                  <th className="p-3.5 font-bold">Trạng thái</th>
                  <th className="p-3.5 font-bold">Ngày tạo</th>
                  <th className="p-3.5 font-bold text-right">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {transfers.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="p-8 text-center text-fg-muted">
                      Chưa có phiếu điều chuyển kho nào phù hợp.
                    </td>
                  </tr>
                ) : (
                  transfers.map((tr) => (
                    <tr key={tr.id} className="hover:bg-muted/20">
                      <td className="p-3.5 mono font-bold text-fg">{tr.transferCode}</td>
                      <td className="p-3.5 font-medium text-fg">{tr.fromStoreName}</td>
                      <td className="p-3.5 font-medium text-fg">{tr.toStoreName}</td>
                      <td className="p-3.5 mono">{tr.items.length} dòng</td>
                      <td className="p-3.5">
                        <span className="px-2.5 py-1 rounded-lg bg-muted border border-line font-semibold text-[11.5px] text-fg">
                          {STATUS_LABELS[tr.status] || tr.status}
                        </span>
                      </td>
                      <td className="p-3.5 mono text-fg-muted">
                        {formatDateTimeVi(tr.createdAt)}
                      </td>
                      <td className="p-3.5 text-right space-x-2">
                        <button
                          type="button"
                          onClick={() => handleOpenDetail(tr.id)}
                          className="inline-flex items-center gap-1 h-8 px-3 rounded-xl bg-primary text-on-primary text-[11.5px] font-semibold cursor-pointer"
                        >
                          <Eye className="w-3.5 h-3.5" />
                          <span>Xử lý</span>
                        </button>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Modal tạo phiếu điều chuyển */}
      <Modal
        isOpen={createOpen}
        onClose={() => setCreateOpen(false)}
        title="Tạo lệnh điều chuyển hàng hóa liên chi nhánh"
        size="lg"
      >
        <form onSubmit={handleCreateTransfer} className="space-y-4 text-caption">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block font-semibold text-fg mb-1">Chi nhánh xuất kho *</label>
              <select
                value={fromStoreId}
                onChange={(e) => setFromStoreId(Number(e.target.value))}
                className="w-full h-10 px-3 rounded-xl border border-line bg-container text-fg font-medium"
              >
                {stores.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block font-semibold text-fg mb-1">Chi nhánh nhận kho *</label>
              <select
                value={toStoreId}
                onChange={(e) => setToStoreId(Number(e.target.value))}
                className="w-full h-10 px-3 rounded-xl border border-line bg-container text-fg font-medium"
              >
                {stores.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="p-3.5 rounded-2xl bg-muted/35 border border-line space-y-3">
            <div className="font-bold text-fg">Thêm sản phẩm điều chuyển</div>
            <div className="flex flex-col sm:flex-row gap-2">
              <select
                value={pickedSkuId}
                onChange={(e) => setPickedSkuId(Number(e.target.value))}
                className="flex-1 h-9 px-3 rounded-xl border border-line bg-container text-fg"
              >
                {allSkus.map((s) => (
                  <option key={s.skuId} value={s.skuId}>
                    {s.label}
                  </option>
                ))}
              </select>
              <input
                type="number"
                min={1}
                value={pickedQty}
                onChange={(e) => setPickedQty(Math.max(1, Number(e.target.value || 1)))}
                className="w-24 h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
              />
              <Button
                type="button"
                variant="secondary"
                size="sm"
                onClick={() => {
                  if (!pickedSkuId) return;
                  setDraftLines((prev) => {
                    const ex = prev.find((l) => l.skuId === pickedSkuId);
                    if (ex) {
                      return prev.map((l) =>
                        l.skuId === pickedSkuId
                          ? { ...l, quantity: l.quantity + pickedQty }
                          : l
                      );
                    }
                    return [...prev, { skuId: pickedSkuId, quantity: pickedQty }];
                  });
                }}
              >
                + Thêm dòng
              </Button>
            </div>

            {draftLines.length > 0 && (
              <div className="divide-y divide-line bg-container rounded-xl border border-line">
                {draftLines.map((l) => {
                  const info = allSkus.find((s) => s.skuId === l.skuId);
                  return (
                    <div
                      key={l.skuId}
                      className="p-2.5 flex items-center justify-between gap-2"
                    >
                      <span className="font-semibold text-fg">{info?.label}</span>
                      <div className="flex items-center gap-2">
                        <span className="mono font-bold">SL: {l.quantity}</span>
                        <button
                          type="button"
                          onClick={() =>
                            setDraftLines((prev) =>
                              prev.filter((x) => x.skuId !== l.skuId)
                            )
                          }
                          className="text-danger cursor-pointer"
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          <div>
            <label className="block font-semibold text-fg mb-1">Ghi chú điều chuyển</label>
            <input
              type="text"
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder="Bổ sung hàng bán cuối tuần cho chi nhánh..."
              className="w-full h-10 px-3 rounded-xl border border-line bg-container text-fg"
            />
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <Button type="button" variant="outline" onClick={() => setCreateOpen(false)}>
              Đóng
            </Button>
            <Button type="submit" variant="primary" isLoading={submitting}>
              Phát hành lệnh điều chuyển
            </Button>
          </div>
        </form>
      </Modal>

      {/* Modal xử lý chi tiết phiếu điều chuyển */}
      <Modal
        isOpen={Boolean(selected)}
        onClose={() => setSelected(null)}
        title={selected ? `Phiếu điều chuyển ${selected.transferCode}` : ''}
        subtitle={
          selected
            ? `${selected.fromStoreName} → ${selected.toStoreName} • ${
                STATUS_LABELS[selected.status] || selected.status
              }`
            : ''
        }
        size="xl"
      >
        {selected && (
          <div className="space-y-4 text-caption">
            <div className="flex flex-wrap items-center justify-between gap-2 p-3.5 rounded-2xl bg-muted/35 border border-line">
              <div>
                <div>
                  Kho xuất: <strong className="text-fg">{selected.fromStoreName}</strong>
                </div>
                <div>
                  Kho nhận: <strong className="text-fg">{selected.toStoreName}</strong>
                </div>
              </div>
              <a
                href={enterpriseOpsService.getTransferPrintUrl(selected.id)}
                target="_blank"
                rel="noreferrer"
                className="inline-flex items-center gap-1.5 h-9 px-3.5 rounded-xl border border-line-strong bg-container hover:bg-hover font-semibold text-fg no-underline"
              >
                <Printer className="w-4 h-4 text-accent-strong" />
                <span>In biên bản điều chuyển</span>
              </a>
            </div>

            <div className="divide-y divide-line rounded-2xl border border-line overflow-hidden">
              {selected.items.map((item) => {
                const hints = inStockHints[item.skuId] || [];
                const scannedList = item.serials.map((s) => s.serialNumber);
                return (
                  <div key={item.id} className="p-4 space-y-2.5">
                    <div className="flex items-center justify-between gap-2">
                      <div>
                        <div className="font-bold text-meta text-fg">
                          {item.productName} — {item.skuName}
                        </div>
                        <div className="mono text-[11.5px] text-fg-muted">
                          Mã SKU: {item.skuCode} • Yêu cầu: {item.requestedQuantity}
                        </div>
                      </div>
                      <span className="mono font-bold text-fg">
                        Đã quét xuất: {scannedList.length}/{item.requestedQuantity}
                      </span>
                    </div>

                    {item.requiresSerial && (
                      <div className="p-3 rounded-xl bg-muted/30 border border-line space-y-2">
                        {scannedList.length > 0 && (
                          <div className="flex flex-wrap gap-1.5">
                            {item.serials.map((sr) => (
                              <span
                                key={sr.id}
                                className="mono text-[11.5px] px-2.5 py-0.5 rounded-md bg-container border border-line font-semibold text-fg"
                              >
                                {sr.serialNumber}{' '}
                                {sr.isReceivedVerified ? '✓ Đã nhận' : ''}
                              </span>
                            ))}
                          </div>
                        )}

                        {selected.status === 'TRANSFER_HOLD' &&
                          canActAsSource &&
                          scannedList.length < item.requestedQuantity && (
                            <div className="space-y-2">
                              <div className="flex gap-2">
                                <input
                                  type="text"
                                  maxLength={15}
                                  value={scanOutInputs[item.id] || ''}
                                  onChange={(e) =>
                                    setScanOutInputs((prev) => ({
                                      ...prev,
                                      [item.id]: e.target.value.replace(/\D/g, ''),
                                    }))
                                  }
                                  placeholder="Quét mã IMEI 15 số tại kho xuất..."
                                  className="flex-1 h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
                                />
                                <Button
                                  size="sm"
                                  variant="primary"
                                  isLoading={actionBusy}
                                  onClick={() => handleScanOut(item.id)}
                                >
                                  Quét xuất
                                </Button>
                                <button
                                  type="button"
                                  onClick={() =>
                                    handleLoadHints(item.skuId, selected.fromStoreId)
                                  }
                                  className="inline-flex items-center gap-1 px-2.5 rounded-xl border border-line bg-container text-[11.5px] font-semibold text-accent-strong cursor-pointer"
                                >
                                  <Sparkles className="w-3.5 h-3.5" />
                                  <span>Gợi ý IMEI</span>
                                </button>
                              </div>
                              {hints.length > 0 && (
                                <div className="flex flex-wrap gap-1">
                                  {hints
                                    .filter((h) => !scannedList.includes(h))
                                    .map((h) => (
                                      <button
                                        key={h}
                                        type="button"
                                        onClick={() => handleScanOut(item.id, h)}
                                        className="mono text-[11px] px-2 py-0.5 rounded bg-accent-tint text-accent-strong font-semibold cursor-pointer"
                                      >
                                        + {h}
                                      </button>
                                    ))}
                                </div>
                              )}
                            </div>
                          )}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>

            {/* Đối soát nhận hàng tại kho đích (quét 100% N IMEI) */}
            {selected.status === 'IN_TRANSIT' &&
              canActAsDest &&
              expectedSerialsOnTransit.length > 0 && (
                <div className="p-4 rounded-2xl bg-accent-tint/35 border border-accent-strong/30 space-y-2.5">
                  <div className="font-bold text-fg flex items-center gap-1.5">
                    <Barcode className="w-4 h-4 text-accent-strong" />
                    <span>
                      Đối soát nhận hàng tại kho đích ({receiveScannedImeis.length}/
                      {expectedSerialsOnTransit.length} IMEI)
                    </span>
                  </div>
                  <div className="flex gap-2">
                    <input
                      type="text"
                      maxLength={15}
                      value={receiveImeiInput}
                      onChange={(e) =>
                        setReceiveImeiInput(e.target.value.replace(/\D/g, ''))
                      }
                      placeholder="Quét mã IMEI nhận thực tế..."
                      className="flex-1 h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
                    />
                    <Button
                      type="button"
                      size="sm"
                      variant="secondary"
                      onClick={() => {
                        const clean = receiveImeiInput.trim();
                        if (clean && !receiveScannedImeis.includes(clean)) {
                          setReceiveScannedImeis((prev) => [...prev, clean]);
                          setReceiveImeiInput('');
                        }
                      }}
                    >
                      Thêm IMEI đối soát
                    </Button>
                  </div>
                  <div className="flex flex-wrap gap-1.5">
                    {expectedSerialsOnTransit.map((im) => {
                      const matched = receiveScannedImeis.includes(im);
                      return (
                        <button
                          key={im}
                          type="button"
                          onClick={() =>
                            setReceiveScannedImeis((prev) =>
                              prev.includes(im)
                                ? prev.filter((x) => x !== im)
                                : [...prev, im]
                            )
                          }
                          className={`mono text-[11px] px-2.5 py-1 rounded-lg border font-semibold cursor-pointer ${
                            matched
                              ? 'bg-success-tint border-success text-success'
                              : 'bg-container border-line text-fg-muted'
                          }`}
                        >
                          {matched ? '✓ ' : '+ Quét nhận: '}
                          {im}
                        </button>
                      );
                    })}
                  </div>
                </div>
              )}

            {/* Action Bar */}
            <div className="flex flex-wrap items-center justify-end gap-2 pt-2 border-t border-line">
              {selected.status === 'PENDING' && canActAsSource && (
                <Button
                  variant="primary"
                  isLoading={actionBusy}
                  leftIcon={<Lock className="w-4 h-4" />}
                  onClick={handleHold}
                >
                  Tiếp nhận &amp; Khóa giữ hàng xuất
                </Button>
              )}

              {selected.status === 'TRANSFER_HOLD' && canActAsSource && (
                <Button
                  variant="primary"
                  isLoading={actionBusy}
                  leftIcon={<Send className="w-4 h-4" />}
                  onClick={handleDispatch}
                >
                  Xác nhận bàn giao vận chuyển
                </Button>
              )}

              {selected.status === 'IN_TRANSIT' && canActAsDest && (
                <Button
                  variant="primary"
                  isLoading={actionBusy}
                  leftIcon={<CheckCircle2 className="w-4 h-4" />}
                  onClick={handleReceive}
                >
                  Xác nhận nhập kho đích hoàn tất
                </Button>
              )}

              {(selected.status === 'PENDING' || selected.status === 'TRANSFER_HOLD') && (
                <Button
                  variant="danger"
                  isLoading={actionBusy}
                  leftIcon={<XCircle className="w-4 h-4" />}
                  onClick={handleCancel}
                >
                  Hủy phiếu &amp; Nhả kho
                </Button>
              )}
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
};
