# 只读诊断：把 Flyway 历史和相关表的结构打出来，用来判断迁移卡在哪一步。
#
# 不改任何东西，只 SELECT / SHOW。
#
# 用法（在 backend 目录下）：
#   .\scripts\db-state.ps1 -User duotodo -Database duotodo

param(
    [string]$User = "duotodo",
    [string]$Database = "duotodo",
    [string]$Mysql = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path $Mysql)) {
    throw "找不到 mysql 客户端：$Mysql（用 -Mysql 指定路径）"
}

$secure = Read-Host "MySQL 密码（$User）" -AsSecureString
$env:MYSQL_PWD = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
    [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))

function Show-Sql([string]$title, [string]$sql) {
    Write-Host ""
    Write-Host "===== $title =====" -ForegroundColor Cyan
    & $Mysql -u $User --database $Database --default-character-set=utf8mb4 -e $sql
    # 这里故意不抛：某张表不存在也要把后面的信息打完
}

try {
    Show-Sql "Flyway 历史" "SELECT installed_rank, version, description, success, checksum FROM flyway_schema_history ORDER BY installed_rank"

    Show-Sql "event 的列" "SHOW COLUMNS FROM ``event``"

    Show-Sql "event 的索引" "SHOW INDEX FROM ``event``"

    Show-Sql "event 的外键" "SELECT constraint_name, column_name, referenced_table_name FROM information_schema.key_column_usage WHERE table_schema = DATABASE() AND table_name = 'event' AND referenced_table_name IS NOT NULL"

    Show-Sql "relation 的列" "SHOW COLUMNS FROM ``relation``"

    Show-Sql "relation 的索引" "SHOW INDEX FROM ``relation``"

    Show-Sql "relation 的外键" "SELECT constraint_name, column_name, referenced_table_name FROM information_schema.key_column_usage WHERE table_schema = DATABASE() AND table_name = 'relation' AND referenced_table_name IS NOT NULL"

    Show-Sql "goal 的外键" "SELECT constraint_name, column_name, referenced_table_name FROM information_schema.key_column_usage WHERE table_schema = DATABASE() AND table_name = 'goal' AND referenced_table_name IS NOT NULL"

    Write-Host ""
    Write-Host "把上面的输出整段贴回来。" -ForegroundColor Green
}
catch {
    Write-Host ""
    Write-Host "脚本本身就失败了：$($_.Exception.Message)" -ForegroundColor Red
    exit 1
}
finally {
    Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
}
