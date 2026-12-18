import React, { useEffect, useMemo, useState } from 'react';
import { Gift, Plus, Smartphone, Trash2 } from 'lucide-react';
import { CrossSellComboItem, DeviceModelItem, Product } from '@/types/models';
import { adminService } from '@/services/adminService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { formatCurrencyVnd } from '@/utils/formatters';

interface ProductMerchandisingModalProps {
  product: Product | null;
  allProducts: Product[];
  onClose: () => void;
  onUpdated: () => void;
}

export const ProductMerchandisingModal: React.FC<ProductMerchandisingModalProps> = ({
  product,
  allProducts,
  onClose,
  onUpdated,
}) => {
  const showToast = useUiStore((s) => s.showToast);

  const [tab, setTab] = useState<'COMBOS' | 'COMPAT'>('COMBOS');
  const [deviceModels, setDeviceModels] = useState<DeviceModelItem[]>([]);
  const [selectedModelIds, setSelectedModelIds] = useState<number[]>([]);
  const [combos, setCombos] = useState<CrossSellComboItem[]>([]);

  const [companionSkuId, setCompanionSkuId] = useState<number>(0);
  const [discountType, setDiscountType] = useState<
    'PERCENTAGE' | 'FIXED_AMOUNT' | 'COMBO_PRICE'
  >('PERCENTAGE');
  const [discountValue, setDiscountValue] = useState<number>(20);
  const [busy, setBusy] = useState(false);

  const companionSkus = useMemo(
    () =>
      allProducts
        .filter((p) => p.productType === 'ACCESSORY' && p.id !== product?.id)
        .flatMap((p) =>
          p.skus.map((s) => ({
            skuId: s.id,
            label: `${p.name} — ${s.name} (${formatCurrencyVnd(s.salePrice)})`,
          }))
        ),
    [allProducts, product?.id]
  );

  useEffect(() => {
    if (companionSkus.length > 0 && !companionSkuId) {
      setCompanionSkuId(companionSkus[0].skuId);
    }
  }, [companionSkus, companionSkuId]);

  useEffect(() => {
    if (!product) return;
    setTab(product.productType === 'PHONE' ? 'COMBOS' : 'COMPAT');
    Promise.all([
      adminService.getDeviceModels(),
      adminService.getProductCompatibilities(product.id),
      adminService.getCrossSellCombos(product.id),
    ])
      .then(([models, compats, comboList]) => {
        setDeviceModels(models);
        setSelectedModelIds(
          compats.map((c: any) => Number(c.deviceModelId)).filter(Boolean)
        );
        setCombos(comboList);
      })
      .catch(() => undefined);
  }, [product]);

  if (!product) return null;

  const handleSaveCompatibilities = async () => {
    setBusy(true);
    try {
      await adminService.updateProductCompatibilities(
        product.id,
        selectedModelIds.map((deviceModelId) => ({ deviceModelId }))
      );
      showToast('Đã lưu danh sách dòng điện thoại tương thích!', 'success');
      onUpdated();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setBusy(false);
    }
  };

  const handleAddCombo = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!companionSkuId) return;
    setBusy(true);
    try {
      await adminService.upsertCrossSellCombo(product.id, {
        companionSkuId,
        discountType,
        discountValue,
        maxQuantityPerOrder: 2,
        isActive: true,
      });
      setCombos(await adminService.getCrossSellCombos(product.id));
      showToast('Đã lưu phụ kiện mua kèm ưu đãi!', 'success');
      onUpdated();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setBusy(false);
    }
  };

  const handleDeleteCombo = async (comboId: number) => {
    try {
      await adminService.deleteCrossSellCombo(comboId);
      setCombos(await adminService.getCrossSellCombos(product.id));
      showToast('Đã xóa cấu hình mua kèm.', 'info');
      onUpdated();
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    }
  };

  return (
    <Modal
      isOpen={Boolean(product)}
      onClose={onClose}
      title={`Mua kèm & Tương thích — ${product.name}`}
      size="lg"
    >
      <div className="space-y-4 text-caption">
        <div className="inline-flex p-1 rounded-2xl border border-line bg-muted/40">
          <button
            type="button"
            onClick={() => setTab('COMBOS')}
            className={`h-8 px-3 rounded-xl font-bold inline-flex items-center gap-1.5 cursor-pointer ${
              tab === 'COMBOS'
                ? 'bg-primary text-on-primary'
                : 'text-fg-muted hover:text-fg'
            }`}
          >
            <Gift className="w-3.5 h-3.5" />
            <span>Phụ kiện mua kèm ưu đãi ({combos.length})</span>
          </button>
          <button
            type="button"
            onClick={() => setTab('COMPAT')}
            className={`h-8 px-3 rounded-xl font-bold inline-flex items-center gap-1.5 cursor-pointer ${
              tab === 'COMPAT'
                ? 'bg-primary text-on-primary'
                : 'text-fg-muted hover:text-fg'
            }`}
          >
            <Smartphone className="w-3.5 h-3.5" />
            <span>Dòng máy tương thích ({selectedModelIds.length})</span>
          </button>
        </div>

        {tab === 'COMBOS' ? (
          <div className="space-y-4">
            <form
              onSubmit={handleAddCombo}
              className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-3"
            >
              <div className="font-bold text-fg">Thêm phụ kiện mua kèm trợ giá</div>
              <select
                value={companionSkuId}
                onChange={(e) => setCompanionSkuId(Number(e.target.value))}
                className="w-full h-9 px-3 rounded-xl border border-line bg-container text-fg"
              >
                {companionSkus.map((s) => (
                  <option key={s.skuId} value={s.skuId}>
                    {s.label}
                  </option>
                ))}
              </select>
              <div className="grid grid-cols-3 gap-2">
                <select
                  value={discountType}
                  onChange={(e) => setDiscountType(e.target.value as any)}
                  className="h-9 px-2.5 rounded-xl border border-line bg-container font-semibold text-fg"
                >
                  <option value="PERCENTAGE">Giảm %</option>
                  <option value="FIXED_AMOUNT">Giảm tiền (₫)</option>
                  <option value="COMBO_PRICE">Đồng giá (₫)</option>
                </select>
                <input
                  type="number"
                  min={1}
                  value={discountValue}
                  onChange={(e) => setDiscountValue(Number(e.target.value))}
                  className="h-9 px-3 rounded-xl border border-line bg-container mono text-fg"
                />
                <Button
                  type="submit"
                  size="sm"
                  variant="primary"
                  isLoading={busy}
                  leftIcon={<Plus className="w-3.5 h-3.5" />}
                >
                  Lưu ưu đãi
                </Button>
              </div>
            </form>

            <div className="divide-y divide-line rounded-2xl border border-line">
              {combos.length === 0 ? (
                <div className="p-5 text-center text-fg-muted">
                  Chưa thiết lập phụ kiện mua kèm cho sản phẩm này.
                </div>
              ) : (
                combos.map((c) => (
                  <div
                    key={c.comboId}
                    className="p-3 flex items-center justify-between gap-2"
                  >
                    <div>
                      <div className="font-bold text-fg">
                        {c.companionProductName} — {c.companionSkuName}
                      </div>
                      <div className="mono text-danger font-bold">
                        Giá kèm: {formatCurrencyVnd(c.comboUnitPrice)}{' '}
                        <span className="text-fg-subtle line-through font-normal">
                          {formatCurrencyVnd(c.originalPrice)}
                        </span>
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => handleDeleteCombo(c.comboId)}
                      className="text-danger p-1.5 cursor-pointer"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                ))
              )}
            </div>
          </div>
        ) : (
          <div className="space-y-3">
            <div className="text-fg-muted">
              Đánh dấu các dòng máy điện thoại tương thích với phụ kiện / linh kiện này:
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 max-h-64 overflow-y-auto p-1">
              {deviceModels.map((dm) => {
                const checked = selectedModelIds.includes(dm.id);
                return (
                  <label
                    key={dm.id}
                    className={`p-2.5 rounded-xl border flex items-center gap-2 cursor-pointer ${
                      checked
                        ? 'border-accent-strong bg-accent-tint/40 font-semibold text-fg'
                        : 'border-line bg-container text-fg-muted'
                    }`}
                  >
                    <input
                      type="checkbox"
                      checked={checked}
                      onChange={(e) =>
                        setSelectedModelIds((prev) =>
                          e.target.checked
                            ? [...prev, dm.id]
                            : prev.filter((id) => id !== dm.id)
                        )
                      }
                    />
                    <span>
                      {dm.brandName} {dm.modelName}
                    </span>
                  </label>
                );
              })}
            </div>
            <div className="flex justify-end">
              <Button
                variant="primary"
                size="sm"
                isLoading={busy}
                onClick={handleSaveCompatibilities}
              >
                Lưu dòng máy tương thích
              </Button>
            </div>
          </div>
        )}
      </div>
    </Modal>
  );
};
