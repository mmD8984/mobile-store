import React, { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Check, Gift, Plus, ShoppingBag, Sparkles } from 'lucide-react';
import { CrossSellComboItem, Product, ProductSku } from '@/types/models';
import { productService } from '@/services/productService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useCartStore } from '@/store/useCartStore';
import { useAuthStore } from '@/store/useAuthStore';
import { useUiStore } from '@/store/useUiStore';
import { formatCurrencyVnd } from '@/utils/formatters';

interface CrossSellComboSectionProps {
  mainProduct: Product;
  selectedMainSku: ProductSku | null;
  mainQuantity: number;
}

export const CrossSellComboSection: React.FC<CrossSellComboSectionProps> = ({
  mainProduct,
  selectedMainSku,
  mainQuantity,
}) => {
  const navigate = useNavigate();
  const user = useAuthStore((s) => s.user);
  const showToast = useUiStore((s) => s.showToast);
  const addComboBundle = useCartStore((s) => s.addComboBundle);

  const [combos, setCombos] = useState<CrossSellComboItem[]>([]);
  const [selectedComboIds, setSelectedComboIds] = useState<number[]>([]);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    productService.getCrossSellCombos(mainProduct.id).then((list) => {
      const inStock = list.filter((c) => c.availableQuantity > 0);
      setCombos(list);
      setSelectedComboIds(inStock.slice(0, 2).map((c) => c.comboId));
    });
  }, [mainProduct.id]);

  const selectedItems = useMemo(
    () => combos.filter((c) => selectedComboIds.includes(c.comboId) && c.availableQuantity > 0),
    [combos, selectedComboIds]
  );

  if (combos.length === 0 || !selectedMainSku) return null;

  const mainEffectivePrice =
    selectedMainSku.flashSalePrice && selectedMainSku.flashSalePrice < selectedMainSku.salePrice
      ? selectedMainSku.flashSalePrice
      : selectedMainSku.salePrice;

  const accessoriesComboTotal = selectedItems.reduce((sum, c) => sum + c.comboUnitPrice, 0);
  const accessoriesSavings = selectedItems.reduce((sum, c) => sum + c.savingsAmount, 0);
  const grandBundleTotal = mainEffectivePrice * mainQuantity + accessoriesComboTotal;

  const toggleCombo = (comboId: number) => {
    setSelectedComboIds((prev) =>
      prev.includes(comboId) ? prev.filter((id) => id !== comboId) : [...prev, comboId]
    );
  };

  const handleAddBundle = async (goToCart: boolean) => {
    if (!user) {
      showToast('Vui lòng đăng nhập để thêm bộ ưu đãi mua kèm vào giỏ hàng.', 'info');
      navigate('/login', { state: { from: `/products/${mainProduct.slug}` } });
      return;
    }
    if (user.role !== 'CUSTOMER') {
      showToast('Tài khoản quản lý không sử dụng giỏ hàng mua lẻ.', 'info');
      return;
    }
    if (selectedItems.length === 0) {
      showToast('Vui lòng chọn ít nhất 1 phụ kiện mua kèm ưu đãi.', 'info');
      return;
    }

    setSubmitting(true);
    try {
      await addComboBundle(
        selectedMainSku.id,
        mainQuantity,
        selectedItems.map((c) => c.comboId)
      );
      showToast(
        `Đã thêm máy kèm ${selectedItems.length} phụ kiện trợ giá (tiết kiệm ${formatCurrencyVnd(
          accessoriesSavings
        )}) vào giỏ hàng!`,
        'success'
      );
      if (goToCart) {
        navigate('/cart');
      }
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể thêm gói mua kèm lúc này.'), 'warning');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <section className="rounded-3xl border border-accent-strong/30 bg-gradient-to-br from-accent-tint/40 via-container to-container p-5 space-y-4 shadow-sm">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
        <div className="flex items-center gap-2.5">
          <div className="w-9 h-9 rounded-2xl bg-accent text-on-accent flex items-center justify-center">
            <Gift className="w-5 h-5" />
          </div>
          <div>
            <h2 className="m-0 text-subsection font-bold text-fg">
              Mua kèm phụ kiện chính hãng — Trợ giá đặc quyền
            </h2>
            <p className="m-0 text-[12px] text-fg-muted">
              Giá ưu đãi tự động áp dụng khi đặt mua cùng {mainProduct.name}
            </p>
          </div>
        </div>
        {accessoriesSavings > 0 && (
          <span className="inline-flex items-center gap-1 px-3 py-1 rounded-full bg-success-tint text-success text-caption font-bold self-start sm:self-center">
            <Sparkles className="w-3.5 h-3.5" />
            <span>Tiết kiệm thêm {formatCurrencyVnd(accessoriesSavings)}</span>
          </span>
        )}
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
        {combos.map((combo) => {
          const checked = selectedComboIds.includes(combo.comboId);
          const outOfStock = combo.availableQuantity <= 0;
          return (
            <div
              key={combo.comboId}
              onClick={() => !outOfStock && toggleCombo(combo.comboId)}
              className={`rounded-2xl border p-3.5 flex items-start gap-3 transition-all ${
                outOfStock
                  ? 'border-line bg-muted/25 opacity-60 cursor-not-allowed'
                  : checked
                  ? 'border-accent-strong bg-container shadow-sm cursor-pointer'
                  : 'border-line bg-container/80 hover:border-fg/30 cursor-pointer'
              }`}
            >
              <button
                type="button"
                disabled={outOfStock}
                aria-label={`Chọn mua kèm ${combo.companionProductName}`}
                className={`mt-1 w-5 h-5 rounded-md border flex items-center justify-center shrink-0 ${
                  checked && !outOfStock
                    ? 'bg-primary border-primary text-on-primary'
                    : 'border-line-strong bg-container'
                }`}
              >
                {checked && !outOfStock && <Check className="w-3.5 h-3.5" />}
              </button>

              {combo.thumbnailUrl && (
                <img
                  src={combo.thumbnailUrl}
                  alt={combo.companionProductName}
                  className="w-14 h-14 rounded-xl object-contain bg-muted/40 p-1 border border-line shrink-0"
                />
              )}

              <div className="min-w-0 flex-1 space-y-1">
                <Link
                  to={`/products/${combo.companionProductSlug}`}
                  onClick={(e) => e.stopPropagation()}
                  className="block text-[13px] font-bold text-fg hover:text-link line-clamp-2 no-underline"
                >
                  {combo.companionProductName}
                </Link>
                <div className="text-[11px] text-fg-muted truncate">
                  {combo.companionSkuName}
                </div>
                <div className="flex items-baseline gap-1.5 flex-wrap">
                  <span className="text-[14.5px] font-extrabold mono text-danger">
                    {formatCurrencyVnd(combo.comboUnitPrice)}
                  </span>
                  <span className="text-[11px] mono text-fg-subtle line-through">
                    {formatCurrencyVnd(combo.originalPrice)}
                  </span>
                </div>
                <div className="text-[11px] font-semibold text-success">
                  {outOfStock
                    ? 'Tạm hết hàng'
                    : `Giảm ngay ${formatCurrencyVnd(combo.savingsAmount)}`}
                </div>
              </div>
            </div>
          );
        })}
      </div>

      <div className="pt-3 border-t border-line flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div className="space-y-0.5">
          <div className="text-caption text-fg-muted">
            Tổng tạm tính ({mainQuantity} máy chính{' '}
            {selectedItems.length > 0 && (
              <>
                <Plus className="inline w-3 h-3 mx-0.5" /> {selectedItems.length} phụ kiện mua kèm
              </>
            )}
            ):
          </div>
          <div className="flex items-baseline gap-2">
            <span className="text-title font-extrabold mono text-danger">
              {formatCurrencyVnd(grandBundleTotal)}
            </span>
            {accessoriesSavings > 0 && (
              <span className="text-caption text-success font-semibold">
                (Đã giảm {formatCurrencyVnd(accessoriesSavings)} tiền phụ kiện)
              </span>
            )}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            disabled={submitting || selectedItems.length === 0}
            onClick={() => handleAddBundle(false)}
            className="h-10 px-4 rounded-xl border border-line-strong bg-container hover:bg-hover text-caption font-bold text-fg disabled:opacity-45 cursor-pointer inline-flex items-center gap-1.5"
          >
            <ShoppingBag className="w-4 h-4 text-accent-strong" />
            <span>Thêm bộ vào giỏ</span>
          </button>
          <button
            type="button"
            disabled={submitting || selectedItems.length === 0}
            onClick={() => handleAddBundle(true)}
            className="h-10 px-4 rounded-xl bg-primary text-on-primary text-caption font-bold shadow-button hover:opacity-95 disabled:opacity-45 cursor-pointer"
          >
            Mua ngay trọn bộ ưu đãi
          </button>
        </div>
      </div>
    </section>
  );
};
