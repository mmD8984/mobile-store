import React from 'react';
import { PackageCheck, ShieldCheck } from 'lucide-react';
import { Product, ProductSku } from '@/types/models';
import { ProductGallery } from './ProductGallery';

interface ProductGalleryAndSpecsProps {
  product: Product;
  selectedSku: ProductSku | null;
  selectedColor?: string | null;
  hasDiscount: boolean;
  discountPercent: number;
}

export const ProductGalleryAndSpecs: React.FC<ProductGalleryAndSpecsProps> = ({
  product,
  selectedSku,
  selectedColor,
  hasDiscount,
  discountPercent,
}) => {
  return (
    <div className="space-y-5">
      {/* Reusable Multi-Angle & Color-Aware Gallery */}
      <ProductGallery
        productName={product.name}
        thumbnailUrl={product.thumbnailUrl}
        images={product.images}
        skus={product.skus}
        selectedSku={selectedSku}
        selectedColor={selectedColor}
        hasDiscount={hasDiscount}
        discountPercent={discountPercent}
        warrantyMonths={product.warrantyMonths}
      />

      {/* Warranty & Policy Highlights */}
      <div className="rounded-2xl border border-line bg-container p-4 space-y-2.5 text-caption">
        <div className="font-semibold text-fg text-meta flex items-center gap-1.5">
          <ShieldCheck className="w-4 h-4 text-accent-strong" />
          <span>Quyền lợi bảo hành & hóa đơn</span>
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5 pt-1">
          <div className="p-2.5 rounded-xl bg-muted/50 border border-line">
            <div className="text-[11px] text-fg-subtle">Thời hạn bảo hành</div>
            <div className="font-semibold text-fg mt-0.5">
              Chính hãng {product.warrantyMonths} tháng
            </div>
          </div>
          <div className="p-2.5 rounded-xl bg-muted/50 border border-line">
            <div className="text-[11px] text-fg-subtle">Thuế giá trị gia tăng</div>
            <div className="font-semibold text-fg mt-0.5">
              Giá đã bao gồm {product.vatRate}% VAT
            </div>
          </div>
          <div className="p-2.5 rounded-xl bg-muted/50 border border-line">
            <div className="text-[11px] text-fg-subtle">Hình thức bảo hành</div>
            <div className="font-semibold text-fg mt-0.5">
              {product.requiresSerial
                ? 'Bảo hành điện tử theo IMEI'
                : 'Bảo hành theo mã đơn hàng'}
            </div>
          </div>
          <div className="p-2.5 rounded-xl bg-muted/50 border border-line">
            <div className="text-[11px] text-fg-subtle">Khối lượng đóng gói</div>
            <div className="font-semibold text-fg mono mt-0.5">
              {selectedSku?.weightGrams ?? product.skus[0]?.weightGrams ?? 200} g
            </div>
          </div>
        </div>
      </div>

      {/* Compatible Devices */}
      {product.compatibleDeviceNames &&
        product.compatibleDeviceNames.length > 0 && (
          <div className="rounded-2xl border border-line bg-container p-4 space-y-2 text-caption">
            <div className="font-semibold text-fg flex items-center gap-1.5">
              <PackageCheck className="w-4 h-4 text-accent-strong" />
              <span>Thiết bị tương thích</span>
            </div>
            <div className="flex flex-wrap gap-1.5">
              {product.compatibleDeviceNames.map((dev) => (
                <span
                  key={dev}
                  className="px-2.5 py-1 rounded-lg bg-muted border border-line font-semibold text-fg"
                >
                  {dev}
                </span>
              ))}
            </div>
          </div>
        )}
    </div>
  );
};
