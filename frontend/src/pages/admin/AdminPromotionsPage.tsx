import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Plus, Ticket, Zap } from 'lucide-react';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import { getApiErrorMessage } from '@/services/apiClient';
import {
  FlashSaleCampaign,
  promotionAndLoyaltyService,
  VoucherItem,
} from '@/services/promotionAndLoyaltyService';
import { Button } from '@/components/ui/Button';
import { Modal } from '@/components/ui/Modal';
import { LoadingState } from '@/components/ui/StateViews';
import { formatCurrencyVnd, formatDateTimeVi } from '@/utils/formatters';

export const AdminPromotionsPage: React.FC = () => {
  const { products, fetchCatalog } = useCatalogStore();
  const showToast = useUiStore((s) => s.showToast);

  const [tab, setTab] = useState<'VOUCHERS' | 'FLASH_SALES'>('VOUCHERS');
  const [vouchers, setVouchers] = useState<VoucherItem[]>([]);
  const [campaigns, setCampaigns] = useState<FlashSaleCampaign[]>([]);
  const [loading, setLoading] = useState(true);

  // Voucher Modal
  const [voucherModalOpen, setVoucherModalOpen] = useState(false);
  const [editingVoucher, setEditingVoucher] = useState<VoucherItem | null>(null);
  const [vCode, setVCode] = useState('');
  const [vName, setVName] = useState('');
  const [vType, setVType] = useState<'PERCENTAGE' | 'FIXED_AMOUNT'>('FIXED_AMOUNT');
  const [vValue, setVValue] = useState<number>(100000);
  const [vMaxDiscount, setVMaxDiscount] = useState<number>(500000);
  const [vMinOrder, setVMinOrder] = useState<number>(1000000);
  const [vQuota, setVQuota] = useState<number>(100);
  const [vPerUser, setVPerUser] = useState<number>(1);
  const [vActive, setVActive] = useState(true);

  // Flash Sale Modal
  const [flashModalOpen, setFlashModalOpen] = useState(false);
  const [fName, setFName] = useState('');
  const [fSkuId, setFSkuId] = useState<number>(0);
  const [fPrice, setFPrice] = useState<number>(9990000);
  const [fQuota, setFQuota] = useState<number>(10);
  const [fMaxPerCustomer, setFMaxPerCustomer] = useState<number>(1);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (products.length === 0) fetchCatalog();
  }, [products.length, fetchCatalog]);

  const allSkus = useMemo(
    () =>
      products.flatMap((p) =>
        p.skus.map((s) => ({
          id: s.id,
          label: `${p.name} — ${s.name} (${formatCurrencyVnd(s.salePrice)})`,
          salePrice: s.salePrice,
        }))
      ),
    [products]
  );

  useEffect(() => {
    if (allSkus.length > 0 && !fSkuId) {
      setFSkuId(allSkus[0].id);
      setFPrice(Math.max(10000, Math.round(allSkus[0].salePrice * 0.85)));
    }
  }, [allSkus, fSkuId]);

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      const [vList, fList] = await Promise.all([
        promotionAndLoyaltyService.getAllVouchersAdmin(),
        promotionAndLoyaltyService.getAllFlashSalesAdmin(),
      ]);
      setVouchers(vList);
      setCampaigns(fList);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải danh sách khuyến mại.'), 'warning');
    } finally {
      setLoading(false);
    }
  }, [showToast]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const openNewVoucher = () => {
    setEditingVoucher(null);
    setVCode('');
    setVName('');
    setVType('FIXED_AMOUNT');
    setVValue(200000);
    setVMaxDiscount(500000);
    setVMinOrder(2000000);
    setVQuota(100);
    setVPerUser(1);
    setVActive(true);
    setVoucherModalOpen(true);
  };

  const openEditVoucher = (v: VoucherItem) => {
    setEditingVoucher(v);
    setVCode(v.code);
    setVName(v.name);
    setVType(v.discountType);
    setVValue(v.discountValue);
    setVMaxDiscount(v.maxDiscountAmount || 500000);
    setVMinOrder(v.minOrderAmount);
    setVQuota(v.totalQuota);
    setVPerUser(v.usageLimitPerUser);
    setVActive(v.isActive);
    setVoucherModalOpen(true);
  };

  const handleSaveVoucher = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    try {
      const now = new Date();
      const end = new Date(now.getTime() + 60 * 24 * 3600 * 1000);
      const payload = {
        code: vCode.trim().toUpperCase(),
        name: vName.trim(),
        discountType: vType,
        discountValue: vValue,
        maxDiscountAmount: vType === 'PERCENTAGE' ? vMaxDiscount : null,
        minOrderAmount: vMinOrder,
        totalQuota: vQuota,
        usageLimitPerUser: vPerUser,
        startAt: editingVoucher ? editingVoucher.startAt : now.toISOString(),
        endAt: editingVoucher ? editingVoucher.endAt : end.toISOString(),
        isActive: vActive,
      };
      if (editingVoucher) {
        await promotionAndLoyaltyService.updateVoucherAdmin(editingVoucher.id, payload);
        showToast('Đã cập nhật mã ưu đãi.', 'success');
      } else {
        await promotionAndLoyaltyService.createVoucherAdmin(payload);
        showToast('Đã tạo mã ưu đãi mới.', 'success');
      }
      setVoucherModalOpen(false);
      await loadData();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setSaving(false);
    }
  };

  const handleCreateFlashSale = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    try {
      const now = new Date();
      const end = new Date(now.getTime() + 72 * 3600 * 1000);
      await promotionAndLoyaltyService.createFlashSaleAdmin({
        name: fName.trim() || 'Giờ Vàng Giá Sốc MobileStore',
        startAt: now.toISOString(),
        endAt: end.toISOString(),
        status: 'ACTIVE',
        items: [
          {
            skuId: fSkuId,
            flashSalePrice: fPrice,
            quotaQuantity: fQuota,
            maxPerCustomer: fMaxPerCustomer,
          },
        ],
      });
      showToast('Đã phát hành chiến dịch Giờ vàng Flash Sale!', 'success');
      setFlashModalOpen(false);
      await loadData();
      fetchCatalog(true);
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="inline-flex p-1 rounded-2xl border border-line bg-container">
          <button
            type="button"
            onClick={() => setTab('VOUCHERS')}
            className={`h-9 px-4 rounded-xl text-caption font-bold inline-flex items-center gap-1.5 cursor-pointer ${
              tab === 'VOUCHERS'
                ? 'bg-primary text-on-primary'
                : 'text-fg-muted hover:text-fg'
            }`}
          >
            <Ticket className="w-4 h-4" />
            <span>Mã giảm giá Voucher ({vouchers.length})</span>
          </button>
          <button
            type="button"
            onClick={() => setTab('FLASH_SALES')}
            className={`h-9 px-4 rounded-xl text-caption font-bold inline-flex items-center gap-1.5 cursor-pointer ${
              tab === 'FLASH_SALES'
                ? 'bg-primary text-on-primary'
                : 'text-fg-muted hover:text-fg'
            }`}
          >
            <Zap className="w-4 h-4" />
            <span>Chiến dịch Giờ vàng ({campaigns.length})</span>
          </button>
        </div>

        {tab === 'VOUCHERS' ? (
          <Button
            variant="primary"
            leftIcon={<Plus className="w-4 h-4" />}
            onClick={openNewVoucher}
          >
            Thêm mã ưu đãi mới
          </Button>
        ) : (
          <Button
            variant="primary"
            leftIcon={<Plus className="w-4 h-4" />}
            onClick={() => setFlashModalOpen(true)}
          >
            Tạo chiến dịch Giờ vàng
          </Button>
        )}
      </div>

      {loading ? (
        <LoadingState message="Đang tải chương trình khuyến mại..." rows={3} />
      ) : tab === 'VOUCHERS' ? (
        <div className="rounded-3xl border border-line bg-container overflow-hidden shadow-sm">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-caption">
              <thead>
                <tr className="bg-muted/50 border-b border-line text-fg-muted">
                  <th className="p-3.5 font-bold">Mã Voucher</th>
                  <th className="p-3.5 font-bold">Tên chương trình</th>
                  <th className="p-3.5 font-bold">Mức giảm</th>
                  <th className="p-3.5 font-bold">Đơn tối thiểu</th>
                  <th className="p-3.5 font-bold">Đã dùng / Tổng suất</th>
                  <th className="p-3.5 font-bold">Trạng thái</th>
                  <th className="p-3.5 font-bold text-right">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {vouchers.map((v) => (
                  <tr key={v.id} className="hover:bg-muted/20">
                    <td className="p-3.5 mono font-extrabold text-fg">{v.code}</td>
                    <td className="p-3.5 font-medium text-fg">{v.name}</td>
                    <td className="p-3.5 mono font-bold text-danger">
                      {v.discountType === 'PERCENTAGE'
                        ? `${v.discountValue}%`
                        : formatCurrencyVnd(v.discountValue)}
                    </td>
                    <td className="p-3.5 mono">{formatCurrencyVnd(v.minOrderAmount)}</td>
                    <td className="p-3.5 mono">
                      {v.usedCount}/{v.totalQuota}
                    </td>
                    <td className="p-3.5">
                      <span
                        className={`px-2 py-0.5 rounded-md text-[11px] font-bold ${
                          v.isActive
                            ? 'bg-success-tint text-success'
                            : 'bg-muted text-fg-muted'
                        }`}
                      >
                        {v.isActive ? 'Đang hoạt động' : 'Tạm khóa'}
                      </span>
                    </td>
                    <td className="p-3.5 text-right">
                      <button
                        type="button"
                        onClick={() => openEditVoucher(v)}
                        className="h-8 px-3 rounded-xl border border-line bg-container hover:bg-hover font-semibold text-fg cursor-pointer"
                      >
                        Chỉnh sửa
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      ) : (
        <div className="space-y-4">
          {campaigns.map((c) => (
            <div
              key={c.id}
              className="rounded-3xl border border-line bg-container p-5 space-y-3 shadow-sm"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h3 className="m-0 text-subsection font-bold text-fg">{c.name}</h3>
                  <div className="text-caption text-fg-muted mono">
                    {formatDateTimeVi(c.startAt)} → {formatDateTimeVi(c.endAt)}
                  </div>
                </div>
                <span className="px-3 py-1 rounded-xl bg-danger-tint text-danger text-caption font-bold">
                  {c.status}
                </span>
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
                {c.items.map((it) => (
                  <div
                    key={it.id}
                    className="p-3 rounded-2xl border border-line bg-muted/25 text-caption space-y-1"
                  >
                    <div className="font-bold text-fg">
                      {it.productName} — {it.skuName}
                    </div>
                    <div className="mono font-extrabold text-danger">
                      {formatCurrencyVnd(it.flashSalePrice)}{' '}
                      <span className="text-fg-subtle line-through font-normal">
                        {formatCurrencyVnd(it.regularSalePrice)}
                      </span>
                    </div>
                    <div className="text-[11.5px] text-fg-muted">
                      Đã bán {it.soldQuantity}/{it.quotaQuantity} suất • Tối đa{' '}
                      {it.maxPerCustomer} máy/khách
                    </div>
                  </div>
                ))}
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Modal Voucher */}
      <Modal
        isOpen={voucherModalOpen}
        onClose={() => setVoucherModalOpen(false)}
        title={editingVoucher ? `Cập nhật mã ${editingVoucher.code}` : 'Tạo mã ưu đãi mới'}
      >
        <form onSubmit={handleSaveVoucher} className="space-y-3.5 text-caption">
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block font-semibold text-fg mb-1">Mã Voucher *</label>
              <input
                type="text"
                required
                value={vCode}
                onChange={(e) => setVCode(e.target.value.toUpperCase())}
                placeholder="MOBILESTORE200K"
                className="w-full h-9 px-3 rounded-xl border border-line bg-container mono uppercase font-bold text-fg"
              />
            </div>
            <div>
              <label className="block font-semibold text-fg mb-1">Loại giảm giá *</label>
              <select
                value={vType}
                onChange={(e) =>
                  setVType(e.target.value as 'PERCENTAGE' | 'FIXED_AMOUNT')
                }
                className="w-full h-9 px-3 rounded-xl border border-line bg-container text-fg font-semibold"
              >
                <option value="FIXED_AMOUNT">Giảm tiền trực tiếp (₫)</option>
                <option value="PERCENTAGE">Giảm theo phần trăm (%)</option>
              </select>
            </div>
          </div>

          <div>
            <label className="block font-semibold text-fg mb-1">Tên chương trình *</label>
            <input
              type="text"
              required
              value={vName}
              onChange={(e) => setVName(e.target.value)}
              placeholder="Giảm ngay 200.000đ cho đơn từ 2 triệu"
              className="w-full h-9 px-3 rounded-xl border border-line bg-container text-fg"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block font-semibold text-fg mb-1">Giá trị giảm *</label>
              <input
                type="number"
                required
                value={vValue}
                onChange={(e) => setVValue(Number(e.target.value))}
                className="w-full h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
              />
            </div>
            <div>
              <label className="block font-semibold text-fg mb-1">Đơn tối thiểu (₫)</label>
              <input
                type="number"
                value={vMinOrder}
                onChange={(e) => setVMinOrder(Number(e.target.value))}
                className="w-full h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block font-semibold text-fg mb-1">Tổng lượt sử dụng</label>
              <input
                type="number"
                min={1}
                value={vQuota}
                onChange={(e) => setVQuota(Number(e.target.value))}
                className="w-full h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
              />
            </div>
            <div>
              <label className="block font-semibold text-fg mb-1">Giới hạn / khách</label>
              <input
                type="number"
                min={1}
                value={vPerUser}
                onChange={(e) => setVPerUser(Number(e.target.value))}
                className="w-full h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
              />
            </div>
          </div>

          <label className="inline-flex items-center gap-2 font-semibold text-fg cursor-pointer">
            <input
              type="checkbox"
              checked={vActive}
              onChange={(e) => setVActive(e.target.checked)}
            />
            <span>Kích hoạt cho phép khách áp dụng ngay</span>
          </label>

          <div className="flex justify-end gap-2 pt-2">
            <Button
              type="button"
              variant="outline"
              onClick={() => setVoucherModalOpen(false)}
            >
              Đóng
            </Button>
            <Button type="submit" variant="primary" isLoading={saving}>
              Lưu mã ưu đãi
            </Button>
          </div>
        </form>
      </Modal>

      {/* Modal Flash Sale */}
      <Modal
        isOpen={flashModalOpen}
        onClose={() => setFlashModalOpen(false)}
        title="Tạo chiến dịch Giờ vàng Flash Sale"
      >
        <form onSubmit={handleCreateFlashSale} className="space-y-3.5 text-caption">
          <div>
            <label className="block font-semibold text-fg mb-1">Tên chiến dịch *</label>
            <input
              type="text"
              required
              value={fName}
              onChange={(e) => setFName(e.target.value)}
              placeholder="Săn Sale Cuối Tuần — Giảm Sâu Chính Hãng"
              className="w-full h-9 px-3 rounded-xl border border-line bg-container text-fg"
            />
          </div>

          <div>
            <label className="block font-semibold text-fg mb-1">
              Chọn sản phẩm tham gia *
            </label>
            <select
              value={fSkuId}
              onChange={(e) => {
                const id = Number(e.target.value);
                setFSkuId(id);
                const found = allSkus.find((s) => s.id === id);
                if (found) setFPrice(Math.round(found.salePrice * 0.88));
              }}
              className="w-full h-9 px-3 rounded-xl border border-line bg-container text-fg"
            >
              {allSkus.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.label}
                </option>
              ))}
            </select>
          </div>

          <div className="grid grid-cols-3 gap-3">
            <div>
              <label className="block font-semibold text-fg mb-1">Giá Giờ vàng (₫)</label>
              <input
                type="number"
                required
                value={fPrice}
                onChange={(e) => setFPrice(Number(e.target.value))}
                className="w-full h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
              />
            </div>
            <div>
              <label className="block font-semibold text-fg mb-1">Tổng suất bán</label>
              <input
                type="number"
                min={1}
                value={fQuota}
                onChange={(e) => setFQuota(Number(e.target.value))}
                className="w-full h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
              />
            </div>
            <div>
              <label className="block font-semibold text-fg mb-1">Tối đa/khách</label>
              <input
                type="number"
                min={1}
                value={fMaxPerCustomer}
                onChange={(e) => setFMaxPerCustomer(Number(e.target.value))}
                className="w-full h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
              />
            </div>
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <Button
              type="button"
              variant="outline"
              onClick={() => setFlashModalOpen(false)}
            >
              Đóng
            </Button>
            <Button type="submit" variant="primary" isLoading={saving}>
              Phát hành chiến dịch
            </Button>
          </div>
        </form>
      </Modal>
    </div>
  );
};
