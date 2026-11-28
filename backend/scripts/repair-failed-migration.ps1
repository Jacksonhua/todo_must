# 清理「失败的迁移」：删掉 flyway_schema_history 里 success = 0 的记录，
# 并把某个迁移半途加上的列撤掉。
#
# 为什么需要：MySQL 没有事务性 DDL，一条迁移跑到一半失败时，前面已经执行的语句不会回滚，
# Flyway 又会留下一条 success = 0 的记录。之后每次启动都只报
# "Detected failed migration"，不会去重跑迁移。
#
# 用法：
#   # 1. 先看状态（不改任何东西）
#   .\scripts\repair-failed-migration.ps1 -User duotodo -Database duotodo
#
#   # 2. 确认输出符合预期，再真的执行
#   .\scripts\repair-failed-migration.ps1 -User duotodo -Database duotodo -Apply
#
# 只处理 V8（event.receiver）这一处：这是唯一一个已知会半途失败的迁移。
# 别的半成品请先看清楚再手动处理，不要盲目 DELETE。

param(
    [string]$User = "duotodo",
    [string]$Database = "duotodo",
    [switch]$Apply,
    [string]$Mysql = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path $Mysql)) {
    throw "找不到 mysql 客户端：$Mysql（用 -Mysql 指定路径）"
}

$secure = Read-Host "MySQL 密码（$User）" -AsSecureString
$env:MYSQL_PWD = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
    [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))

function Invoke-MySql([string]$sql) {
    $out = & $Mysql -u $User --database $Database --default-character-set=utf8mb4 -e $sql
    if ($LASTEXITCODE -ne 0) {
        throw "mysql 执行失败 (exit $LASTEXITCODE)"
    }
    $out
}

try {
    Write-Host "== 失败的迁移记录 ==" -ForegroundColor Cyan
    Invoke-MySql "SELECT version, description, success FROM flyway_schema_history WHERE success = 0"

    Write-Host "== event.receiver_id 是否存在 ==" -ForegroundColor Cyan
    $column = Invoke-MySql "SHOW COLUMNS FROM ``event`` LIKE 'receiver_id'"

    if (-not $column) {
        Write-Host "不存在（这一句没执行过）"
    }
    else {
        Write-Host "存在（说明 V8 的第一句已经提交了，要撤掉）"
    }

    if (-not $Apply) {
        Write-Host ""
        Write-Host "上面是只读检查。确认无误后加 -Apply 再跑一次。" -ForegroundColor Yellow
        return
    }

    Write-Host ""
    Write-Host "== 开始修复 ==" -ForegroundColor Cyan

    if ($column) {
        Invoke-MySql "ALTER TABLE ``event`` DROP COLUMN ``receiver_id``"
        Write-Host "已删除 event.receiver_id"
    }

    Invoke-MySql "DELETE FROM flyway_schema_history WHERE version = '8' AND success = 0"
    Write-Host "已删除 V8 的失败记录"

    Write-Host ""
    Write-Host "== 修复后 ==" -ForegroundColor Cyan
    Invoke-MySql "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5"

    Write-Host ""
    Write-Host "下一步：先跑 .\scripts\migration-dryrun.ps1 验一遍，再启动后端。" -ForegroundColor Green
}
catch {
    Write-Host ""
    Write-Host "失败：$($_.Exception.Message)" -ForegroundColor Red
    exit 1
}
finally {
    Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
}
