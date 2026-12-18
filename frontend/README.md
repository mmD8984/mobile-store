# Frontend — Website Bán Điện Thoại, Linh Kiện & Phụ Kiện Tích Hợp Định Vị Cửa Hàng Google Maps

Dự án Front-End phát triển bằng **React 18 + TypeScript + Vite + Tailwind CSS + Google Maps JavaScript API**, kết nối với Back-End **Spring Boot REST API** và CSDL **PostgreSQL (`mobile_store_db`)**.

## Cấu trúc thư mục (`frontend/src`)

```text
frontend/
├── .env.example                     # Biến môi trường mẫu (API URL, Google Maps Key, OAuth Client ID)
├── index.html                       # Entry HTML
├── package.json                     # Khai báo thư viện React, TypeScript, Google Maps, Zustand, Axios
├── tsconfig.json                    # Cấu hình TypeScript
├── vite.config.ts                   # Cấu hình Vite & Proxy /api sang Spring Boot (port 8080)
└── src/
    ├── components/
    │   ├── layout/
    │   │   └── MainStorefrontLayout.tsx # Layout tổng thể, Thanh chọn vị trí GPS & Chuyển đổi 3 Role
    │   └── map/
    │       └── StoreMapLocator.tsx      # Bản đồ Google Maps, Tìm cửa hàng gần nhất còn hàng & Chỉ đường
    ├── pages/
    │   ├── storefront/
    │   │   ├── HomePage.tsx             # Xem, tìm kiếm, lọc Điện thoại / Linh kiện / Phụ kiện
    │   │   ├── ProductDetailPage.tsx    # Chọn biến thể SKU & Xem kho gần nhất còn hàng trên Google Maps
    │   │   ├── StoreLocatorPage.tsx     # Định vị hệ thống cửa hàng, lọc sản phẩm còn hàng & Chỉ đường
    │   │   ├── CartAndCheckoutPage.tsx  # Giỏ hàng, Đặt giao hàng hoặc Nhận tại cửa hàng, Thanh toán
    │   │   ├── CustomerOrdersPage.tsx   # Theo dõi trạng thái đơn hàng
    │   │   └── LoginPage.tsx            # Đăng nhập SĐT (OTP) / Google OAuth 2.0 & Cập nhật hồ sơ
    │   ├── staff/
    │   │   └── StaffPortalPage.tsx      # Nhân viên cửa hàng: Xử lý đơn hàng & Kiểm tra/Cập nhật tồn kho
    │   └── admin/
    │       └── AdminPortalPage.tsx      # Quản trị viên: Quản lý cửa hàng (Tọa độ GPS), Sản phẩm & Thống kê
    ├── routes/
    │   └── AppRoutes.tsx                # Định tuyến toàn ứng dụng
    ├── services/
    │   ├── apiClient.ts                 # Axios Instance gắn JWT Bearer Token
    │   ├── mockData.ts                  # Dữ liệu mẫu đồng bộ với mobile_store_db khi chưa bật Backend
    │   ├── storeLocatorService.ts       # Nghiệp vụ định vị cửa hàng gần nhất còn sản phẩm cần mua
    │   ├── productService.ts            # API Sản phẩm, Biến thể SKU & Đánh giá
    │   └── orderService.ts              # API Đơn hàng & Cập nhật trạng thái
    ├── store/
    │   ├── useLocationStore.ts          # Quản lý tọa độ GPS người dùng (HTML5 Geolocation API)
    │   ├── useAuthStore.ts              # Quản lý trạng thái đăng nhập & phân quyền (CUSTOMER, STAFF, ADMIN)
    │   └── useCartStore.ts              # Quản lý Giỏ hàng & Kênh nhận hàng
    ├── types/
    │   ├── enums.ts                     # Kiểu liệt kê đồng bộ với PostgreSQL & Spring Boot
    │   └── models.ts                    # Interfaces cho Store, Product, ProductSku, StoreInventory, Order...
    └── utils/
        ├── geoDistance.ts               # Công thức Haversine tính khoảng cách km & Link chỉ đường Google Maps
        └── formatters.ts                # Định dạng tiền tệ VNĐ, khoảng cách & nhãn trạng thái
```

## Hướng dẫn chạy

```bash
cd frontend
npm install
npm run dev
```
Truy cập tại: `http://localhost:3000`
