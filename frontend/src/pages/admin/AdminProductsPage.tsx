import React, { useCallback, useEffect, useState } from 'react';
import {
  Edit3,
  Eye,
  EyeOff,
  Gift,
  ImageOff,
  Layers,
  Plus,
  RefreshCw,
  Search,
} from 'lucide-react';
import { Brand, Category, Product } from '@/types/models';
import { adminService } from '@/services/adminService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import { DataColumn, DataTable } from '@/components/ui/DataTable';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Pagination } from '@/components/ui/Pagination';
import { ProductFormModal } from '@/components/admin/ProductFormModal';
import { SkuManagementModal } from '@/components/admin/SkuManagementModal';
import { ProductMerchandisingModal } from '@/components/admin/ProductMerchandisingModal';
import { formatCurrencyVnd, getProductTypeLabel } from '@/utils/formatters';

const PAGE_SIZE = 15;

export const AdminProductsPage: React.FC = () => {
  const showToast = useUiStore((s) => s.showToast);
  const fetchCatalog = useCatalogStore((s) => s.fetchCatalog);

  const [products, setProducts] = useState<Product[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [brands, setBrands] = useState<Brand[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  const [keyword, setKeyword] = useState('');
  const [typeFilter, setTypeFilter] = useState('ALL');
  const [categoryFilter, setCategoryFilter] = useState<number | undefined>();
  const [brandFilter, setBrandFilter] = useState<number | undefined>();
  const [page, setPage] = useState(1);

  const [formOpen, setFormOpen] = useState(false);
  const [editingProduct, setEditingProduct] = useState<Product | null>(null);
  const [skuModalProductId, setSkuModalProductId] = useState<number | null>(null);
  const [merchandisingProductId, setMerchandisingProductId] = useState<number | null>(null);
  const [isBusy, setIsBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const loadData = useCallback(async () => {
    setIsLoading(true);
    try {
      const [prods, cats, brs] = await Promise.all([
        adminService.getProducts({
          keyword,
          productType: typeFilter,
          categoryId: categoryFilter,
          brandId: brandFilter,
        }),
        adminService.getCategories(),
        adminService.getBrands(),
      ]);
      setProducts(prods);
      setCategories(cats);
      setBrands(brs);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải danh sách sản phẩm.'), 'warning');
    } finally {
      setIsLoading(false);
    }
  }, [keyword, typeFilter, categoryFilter, brandFilter, showToast]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const totalPages = Math.max(1, Math.ceil(products.length / PAGE_SIZE));
  const safePage = Math.min(page, totalPages);
  const paged = products.slice(
    (safePage - 1) * PAGE_SIZE,
    safePage * PAGE_SIZE
  );

  const activeSkuModalProduct =
    products.find((p) => p.id === skuModalProductId) || null;
  const activeMerchandisingProduct =
    products.find((p) => p.id === merchandisingProductId) || null;

  const columns: DataColumn<Product>[] = [
    {
      key: 'name',
      header: 'Sản phẩm cha',
      render: (row) => (
        <div className="flex items-center gap-3">
          {row.thumbnailUrl ? (
            <img
              src={row.thumbnailUrl}
              alt={row.name}
              className="w-11 h-11 rounded-xl border border-line bg-muted/40 p-1 object-contain shrink-0"
            />
          ) : (
            <div
              title="Chưa có ảnh thực tế"
              className="w-11 h-11 rounded-xl border border-dashed border-warning/60 bg-warning-tint/40 flex items-center justify-center text-warning shrink-0"
            >
              <ImageOff className="w-4 h-4" />
            </div>
          )}
          <div className="min-w-0">
            <div className="font-bold text-fg line-clamp-1">{row.name}</div>
            <div className="text-[11px] text-fg-muted">
              {row.brandName} • {row.categoryName} •{' '}
              <span>{row.images?.length || 0} ảnh</span>
            </div>
          </div>
        </div>
      ),
    },
    {
      key: 'type',
      header: 'Nhóm hàng',
      render: (row) => (
        <Badge tone="info">{getProductTypeLabel(row.productType)}</Badge>
      ),
    },
    {
      key: 'price',
      header: 'Khoảng giá bán',
      align: 'right',
      render: (row) => (
        <div className="text-right">
          <div className="mono font-bold text-danger">
            {formatCurrencyVnd(row.minPrice)}
          </div>
          {row.maxPrice > row.minPrice && (
            <div className="mono text-[11px] text-fg-subtle">
              đến {formatCurrencyVnd(row.maxPrice)}
            </div>
          )}
        </div>
      ),
    },
    {
      key: 'skus',
      header: 'Số SKU',
      align: 'center',
      render: (row) => (
        <span className="mono font-semibold text-fg">{row.skus.length}</span>
      ),
    },
    {
      key: 'status',
      header: 'Trạng thái',
      render: (row) =>
        row.isActive !== false ? (
          <Badge tone="success">Đang kinh doanh</Badge>
        ) : (
          <Badge tone="neutral">Tạm ẩn</Badge>
        ),
    },
    {
      key: 'actions',
      header: 'Thao tác',
      align: 'right',
      render: (row) => (
        <div className="inline-flex items-center justify-end gap-1.5">
          <Button
            variant="ghost"
            size="sm"
            leftIcon={<Gift className="w-3.5 h-3.5 text-accent-strong" />}
            onClick={() => setMerchandisingProductId(row.id)}
          >
            Mua kèm / Máy
          </Button>
          <Button
            variant="ghost"
            size="sm"
            leftIcon={<Layers className="w-3.5 h-3.5" />}
            onClick={() => setSkuModalProductId(row.id)}
          >
            Phiên bản
          </Button>
          <Button
            variant="secondary"
            size="sm"
            leftIcon={<Edit3 className="w-3.5 h-3.5" />}
            onClick={() => {
              setEditingProduct(row);
              setFormError(null);
              setFormOpen(true);
            }}
          >
            Sửa
          </Button>
          <Button
            variant="outline"
            size="sm"
            leftIcon={
              row.isActive !== false ? (
                <EyeOff className="w-3.5 h-3.5" />
              ) : (
                <Eye className="w-3.5 h-3.5" />
              )
            }
            onClick={async () => {
              try {
                await adminService.toggleProductVisibility(
                  row.id,
                  row.isActive === false
                );
                showToast('Đã cập nhật trạng thái kinh doanh.', 'info');
                loadData();
                fetchCatalog(true);
              } catch (err) {
                showToast(getApiErrorMessage(err), 'warning');
              }
            }}
          >
            {row.isActive !== false ? 'Ẩn' : 'Mở lại'}
          </Button>
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      {/* Filter Bar */}
      <div className="rounded-3xl border border-line bg-container p-4 flex flex-wrap items-center justify-between gap-3 shadow-sm">
        <div className="flex flex-wrap items-center gap-2">
          <select
            aria-label="Nhóm hàng"
            value={typeFilter}
            onChange={(e) => {
              setTypeFilter(e.target.value);
              setPage(1);
            }}
            className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
          >
            <option value="ALL">Mọi nhóm hàng</option>
            <option value="PHONE">Điện thoại</option>
            <option value="ACCESSORY">Phụ kiện</option>
            <option value="COMPONENT">Linh kiện</option>
          </select>

          <select
            aria-label="Danh mục"
            value={categoryFilter ?? ''}
            onChange={(e) => {
              setCategoryFilter(
                e.target.value ? Number(e.target.value) : undefined
              );
              setPage(1);
            }}
            className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
          >
            <option value="">Tất cả danh mục</option>
            {categories.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>

          <select
            aria-label="Thương hiệu"
            value={brandFilter ?? ''}
            onChange={(e) => {
              setBrandFilter(
                e.target.value ? Number(e.target.value) : undefined
              );
              setPage(1);
            }}
            className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
          >
            <option value="">Tất cả thương hiệu</option>
            {brands.map((b) => (
              <option key={b.id} value={b.id}>
                {b.name}
              </option>
            ))}
          </select>

          <div className="relative">
            <Search className="w-4 h-4 text-fg-subtle absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={keyword}
              onChange={(e) => {
                setKeyword(e.target.value);
                setPage(1);
              }}
              placeholder="Tìm tên sản phẩm..."
              className="h-9 pl-9 pr-3 w-56 rounded-xl border border-line bg-muted/50 focus:bg-container focus:border-fg text-caption text-fg outline-none"
            />
          </div>
        </div>

        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={loadData}
            leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
          >
            Làm mới
          </Button>
          <Button
            variant="primary"
            size="sm"
            leftIcon={<Plus className="w-4 h-4" />}
            onClick={() => {
              setEditingProduct(null);
              setFormError(null);
              setFormOpen(true);
            }}
          >
            Thêm sản phẩm
          </Button>
        </div>
      </div>

      <DataTable
        columns={columns}
        data={paged}
        rowKey={(row) => row.id}
        isLoading={isLoading}
        emptyMessage="Không tìm thấy sản phẩm phù hợp."
      />

      <Pagination
        currentPage={safePage}
        totalPages={totalPages}
        totalItems={products.length}
        pageSize={PAGE_SIZE}
        onPageChange={setPage}
      />

      <ProductFormModal
        isOpen={formOpen}
        editingProduct={editingProduct}
        categories={categories}
        brands={brands}
        isBusy={isBusy}
        error={formError}
        onClose={() => setFormOpen(false)}
        onSubmit={async (payload) => {
          setIsBusy(true);
          setFormError(null);
          try {
            if (editingProduct) {
              await adminService.updateProduct(editingProduct.id, payload);
              showToast('Đã cập nhật thông tin sản phẩm.', 'success');
            } else {
              await adminService.createProduct(payload);
              showToast('Đã tạo sản phẩm mới thành công.', 'success');
            }
            loadData();
            fetchCatalog(true);
            return true;
          } catch (err) {
            setFormError(getApiErrorMessage(err));
            return false;
          } finally {
            setIsBusy(false);
          }
        }}
      />

      <SkuManagementModal
        product={activeSkuModalProduct}
        onClose={() => setSkuModalProductId(null)}
        onUpdated={() => {
          loadData();
          fetchCatalog(true);
        }}
      />

      <ProductMerchandisingModal
        product={activeMerchandisingProduct}
        allProducts={products}
        onClose={() => setMerchandisingProductId(null)}
        onUpdated={() => {
          loadData();
          fetchCatalog(true);
        }}
      />
    </div>
  );
};
