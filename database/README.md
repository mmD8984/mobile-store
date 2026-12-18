# Cơ Sở Dữ Liệu `mobile_store_db` (Hướng A — Chia Theo Tầng Cấu Trúc Flyway)

Thư mục này chứa toàn bộ thiết kế Cơ sở dữ liệu **PostgreSQL 17** cho dự án **Website Bán Điện Thoại & Phụ Kiện Đa Chi Nhánh (Omnichannel O2O - 44 Chức năng — Chuẩn hóa 100% theo Đặc tả v3)**, được tổ chức theo **Hướng A (Chia theo 4 tầng cấu trúc Flyway Migration)**.

---

## 1. Cấu trúc thư mục `D:\AntigravityIDE\tot-nghiep\database`

```text
database/
├── 00_create_database.sql                       # Script khởi tạo database mobile_store_db (UTF-8)
├── setup_mobile_store_db.ps1                    # Script PowerShell tự động tạo DB và chạy V1 -> V4
├── application-flyway-example.yml               # Cấu hình mẫu cho Spring Boot trong IntelliJ IDEA
├── schema.sql                                   # Bản gộp toàn bộ Schema (dùng để tra cứu / in phụ lục tiểu luận)
├── seed_sample_data.sql                         # Bản gộp dữ liệu mẫu kiểm thử
└── migration/                                   # Bộ 4 file Flyway Migration chuẩn (copy vào src/main/resources/db/migration)
    ├── V1__init_extensions_and_functions.sql    # Tầng 1: Extensions (pgcrypto, pg_trgm, unaccent) & Hàm Haversine, Luhn IMEI
    ├── V2__init_tables_and_indexes.sql          # Tầng 2: 45 Bảng vật lý, Ràng buộc CHECK, Khóa ngoại & GIN/Spatial Indexes
    ├── V3__init_triggers_and_views.sql          # Tầng 3: Triggers đồng bộ Rating/Chống spam review & 3 Views nghiệp vụ
    └── V4__seed_sample_data.sql                 # Tầng 4: 4 Hạng thẻ VIP (0/10tr/30tr/50tr), 8 System Configs, 3 Showroom, 3 Role & IMEI
```

---

## 2. Hướng dẫn tích hợp với IntelliJ IDEA (Spring Boot Backend)

1. **Thêm dependency vào `pom.xml` (Maven) hoặc `build.gradle` (Gradle):**
   ```xml
   <dependency>
       <groupId>org.springframework.boot</groupId>
       <artifactId>spring-boot-starter-data-jpa</artifactId>
   </dependency>
   <dependency>
       <groupId>org.postgresql</groupId>
       <artifactId>postgresql</artifactId>
       <scope>runtime</scope>
   </dependency>
   <dependency>
       <groupId>org.flywaydb</groupId>
       <artifactId>flyway-core</artifactId>
   </dependency>
   <dependency>
       <groupId>org.flywaydb</groupId>
       <artifactId>flyway-database-postgresql</artifactId>
   </dependency>
   ```
2. **Copy thư mục `migration` vào project Spring Boot:**
   * Copy 4 file `V1__...sql` đến `V4__...sql` trong `database/migration/` vào đường dẫn `src/main/resources/db/migration/` của project Spring Boot.
3. **Tạo database `mobile_store_db` trên PostgreSQL 17:**
   * Mở PowerShell tại `D:\AntigravityIDE\tot-nghiep` và chạy:
     ```powershell
     # Cách 1: Chỉ tạo DB rỗng 'mobile_store_db', để Spring Boot tự chạy Flyway V1 -> V4 khi khởi động
     .\database\setup_mobile_store_db.ps1 -OnlyCreateEmptyDb

     # Cách 2: Tạo DB 'mobile_store_db' và nạp trực tiếp V1 -> V4 ngay lập tức
     .\database\setup_mobile_store_db.ps1
     ```
4. **Cấu hình `application.yml`:**
   * Tham khảo file [application-flyway-example.yml](file:///d:/AntigravityIDE/tot-nghiep/database/application-flyway-example.yml) với URL `jdbc:postgresql://localhost:5432/mobile_store_db` và `ddl-auto: validate`.
