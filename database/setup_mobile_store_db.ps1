param(
    [string]$DbHost = "localhost",
    [int]$DbPort = 5432,
    [string]$DbUser = "postgres",
    [string]$DbName = "mobile_store_db",
    [switch]$OnlyCreateEmptyDb = $false
)

$ErrorActionPreference = "Stop"
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$ProjectRoot = Split-Path -Parent $ScriptDir
$BackendDir = Join-Path $ProjectRoot "backend"
$MigrationDir = Join-Path $ScriptDir "migration"
$PsqlCmd = if (Get-Command psql -ErrorAction SilentlyContinue) { "psql" } else { "C:\Program Files\PostgreSQL\17\bin\psql.exe" }

if ($DbName -notmatch '^[a-zA-Z0-9_]+$') {
    throw "Tên cơ sở dữ liệu không hợp lệ: '$DbName'."
}

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host " ĐỒNG BỘ & KHỞI TẠO CƠ SỞ DỮ LIỆU FLYWAY: $DbName" -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

# Nạp mật khẩu từ biến môi trường PGPASSWORD / DB_PASSWORD hoặc file .env cục bộ (nếu có)
if (-not $env:PGPASSWORD) {
    if ($env:DB_PASSWORD) {
        $env:PGPASSWORD = $env:DB_PASSWORD
    } else {
        $EnvFile = Join-Path $ProjectRoot ".env"
        if (Test-Path $EnvFile) {
            foreach ($line in Get-Content $EnvFile) {
                if ($line -match '^\s*DB_PASSWORD\s*=\s*(.+)\s*$') {
                    $val = $Matches[1].Trim()
                    if (-not $val.StartsWith("<")) {
                        $env:PGPASSWORD = $val
                    }
                }
            }
        }
    }
}

if (-not $env:PGPASSWORD) {
    $SecurePwd = Read-Host -Prompt "Nhập mật khẩu cho tài khoản PostgreSQL '$DbUser'" -AsSecureString
    $BSTR = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($SecurePwd)
    $env:PGPASSWORD = [System.Runtime.InteropServices.Marshal]::PtrToStringAuto($BSTR)
}

$env:PGCLIENTENCODING = "UTF8"

Write-Host "`n[1/3] Kiểm tra và khởi tạo Database '$DbName' (nếu chưa tồn tại)..." -ForegroundColor Yellow
$Exists = ("" + (& $PsqlCmd -h $DbHost -p $DbPort -U $DbUser -d postgres -t -A -c "SELECT count(*) FROM pg_database WHERE datname = '$DbName';")).Trim()
if ($Exists -ne "1") {
    & $PsqlCmd -h $DbHost -p $DbPort -U $DbUser -d postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE $DbName WITH ENCODING 'UTF8' TEMPLATE template0;"
    & $PsqlCmd -h $DbHost -p $DbPort -U $DbUser -d postgres -v ON_ERROR_STOP=1 -c "COMMENT ON DATABASE $DbName IS 'MobileStore Omnichannel O2O PostgreSQL Database';"
    Write-Host "  -> Đã tạo mới Database '$DbName'." -ForegroundColor Green
} else {
    Write-Host "  -> Database '$DbName' đã tồn tại." -ForegroundColor Gray
}

if ($OnlyCreateEmptyDb) {
    Write-Host "`nHOÀN TẤT tạo database rỗng '$DbName'. Khi khởi động Spring Boot, Flyway sẽ tự động thực thi toàn bộ migration." -ForegroundColor Green
    exit 0
}

Write-Host "`n[2/3] Kiểm tra trạng thái schema và lịch sử Flyway của '$DbName'..." -ForegroundColor Yellow
$CheckSql = @"
SELECT
    CASE WHEN to_regclass('public.flyway_schema_history') IS NOT NULL THEN '1' ELSE '0' END || '|' ||
    (SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE' AND table_name <> 'flyway_schema_history');
"@
$StateRaw = (& $PsqlCmd -h $DbHost -p $DbPort -U $DbUser -d $DbName -t -A -c $CheckSql).Trim()
$Parts = $StateRaw.Split("|")
$HasFlyway = $Parts[0] -eq "1"
$TableCount = [int]$Parts[1]

$JdbcUrl = "jdbc:postgresql://${DbHost}:${DbPort}/${DbName}"
$FlywayLoc = "filesystem:$($MigrationDir.Replace('\','/'))"
$MvnCmd = Join-Path $BackendDir "mvnw.cmd"

if (-not $HasFlyway -and $TableCount -gt 0) {
    Write-Host "  -> Phát hiện Database hiện có ($TableCount bảng) từng chạy migration thủ công (chưa có flyway_schema_history)." -ForegroundColor Yellow
    Write-Host "  -> Đang đối chiếu schema & dữ liệu thực tế với mốc V10..V13 trước khi thiết lập Baseline..." -ForegroundColor Yellow

    $VerifySchemaSql = @"
SELECT
    (SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE') || '|' ||
    (SELECT count(*) FROM information_schema.views WHERE table_schema='public') || '|' ||
    (SELECT count(*) FROM pg_constraint WHERE conname='chk_inv_tx_type' AND pg_get_constraintdef(oid) LIKE '%STOCKTAKE_ADJUST%') || '|' ||
    (SELECT count(*) FROM information_schema.columns WHERE table_name='order_items' AND column_name='sku_code_snapshot') || '|' ||
    (SELECT count(*) FROM product_images) || '|' ||
    (SELECT count(*) FROM information_schema.columns WHERE table_name='products' AND column_name='highlights') || '|' ||
    (SELECT count(*) FROM products WHERE length(coalesce(description,'')) > 200) || '|' ||
    (SELECT count(*) FROM information_schema.columns WHERE table_name='orders' AND column_name='pickup_code') || '|' ||
    (SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE' AND table_name='sepay_webhook_events') || '|' ||
    (SELECT count(*) FROM pg_constraint WHERE conname='chk_orders_payment_method' AND pg_get_constraintdef(oid) NOT LIKE '%VNPAY%');
"@
    $VerifyRaw = (& $PsqlCmd -h $DbHost -p $DbPort -U $DbUser -d $DbName -t -A -c $VerifySchemaSql).Trim()
    $V = $VerifyRaw.Split("|")
    $VTables = [int]$V[0]
    $VViews = [int]$V[1]
    $HasV6 = [int]$V[2] -ge 1
    $HasV7 = [int]$V[3] -ge 1
    $V8Images = [int]$V[4]
    $HasV9 = [int]$V[5] -ge 1
    $V10Descs = [int]$V[6]
    $HasV11 = [int]$V[7] -ge 1
    $HasV12 = [int]$V[8] -ge 1
    $HasV13 = [int]$V[9] -ge 1

    $BaselineVersion = $null
    $BaselineDescription = $null
    $IsBaseV10 = ($VTables -ge 45 -and $VViews -eq 3 -and $HasV6 -and $HasV7 -and $V8Images -ge 700 -and $HasV9 -and $V10Descs -ge 95)

    if ($IsBaseV10) {
        if ($VTables -ge 46 -and $HasV11 -and $HasV12 -and $HasV13) {
            $BaselineVersion = "13"
            $BaselineDescription = "Verified existing database at V13"
        } elseif ($VTables -ge 46 -and $HasV11 -and $HasV12) {
            $BaselineVersion = "12"
            $BaselineDescription = "Verified existing database at V12"
        } elseif ($VTables -eq 45 -and $HasV11 -and -not $HasV12) {
            $BaselineVersion = "11"
            $BaselineDescription = "Verified existing database at V11"
        } elseif ($VTables -eq 45 -and -not $HasV12) {
            $BaselineVersion = "10"
            $BaselineDescription = "Verified existing database at V10"
        }
    }

    if ($BaselineVersion) {
        Write-Host "  -> XÁC MINH THÀNH CÔNG: Schema khớp phiên bản V$BaselineVersion ($VTables bảng, $VViews views, $V8Images ảnh, $V10Descs mô tả chi tiết)." -ForegroundColor Green
        Write-Host "  -> Thiết lập Flyway Baseline tại phiên bản $BaselineVersion..." -ForegroundColor Cyan
        Push-Location $BackendDir
        try {
            & $MvnCmd -q org.flywaydb:flyway-maven-plugin:baseline `
                "-Dflyway.url=$JdbcUrl" `
                "-Dflyway.user=$DbUser" `
                "-Dflyway.password=$($env:PGPASSWORD)" `
                "-Dflyway.locations=$FlywayLoc" `
                "-Dflyway.placeholderReplacement=false" `
                "-Dflyway.baselineVersion=$BaselineVersion" `
                "-Dflyway.baselineDescription=$BaselineDescription"
            if ($LASTEXITCODE -ne 0) { throw "Flyway baseline thất bại." }
        } finally {
            Pop-Location
        }
    } else {
        throw "CHẶN AN TOÀN: Database '$DbName' có $VTables bảng nhưng không khớp dấu vết phiên bản V10..V13 (chi tiết: $VerifyRaw). Không tự động baseline để tránh sai lệch lịch sử migration!"
    }
}

Write-Host "`n[3/3] Thực thi Flyway Migrate lên phiên bản mới nhất..." -ForegroundColor Yellow
Push-Location $BackendDir
try {
    & $MvnCmd org.flywaydb:flyway-maven-plugin:migrate `
        "-Dflyway.url=$JdbcUrl" `
        "-Dflyway.user=$DbUser" `
        "-Dflyway.password=$($env:PGPASSWORD)" `
        "-Dflyway.locations=$FlywayLoc" `
        "-Dflyway.placeholderReplacement=false"
    if ($LASTEXITCODE -ne 0) { throw "Flyway migrate thất bại." }
} finally {
    Pop-Location
}

Write-Host "`nHOÀN TẤT! Cơ sở dữ liệu '$DbName' đã đồng bộ đầy đủ đến migration mới nhất qua Flyway." -ForegroundColor Green
