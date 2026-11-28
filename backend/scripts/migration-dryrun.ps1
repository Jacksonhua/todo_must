# 在**临时空库**上按顺序跑一遍所有 Flyway 迁移，验证 SQL 能不能在真 MySQL 上过。
#
# 为什么需要：H2 测试跑的是手写的 schema-h2.sql，不是这些迁移文件。
# 索引和外键的耦合（比如「删掉某个索引会让外键悬空」）只有真库会报错。
#
# 用法（在 backend 目录下）：
#   .\scripts\migration-dryrun.ps1 -User root
#
# 它会：建一个临时库 → 依次 source V*.sql → 报第一个失败的语句 → 删掉临时库。
# 不会碰你自己的 duotodo 库。

param(
    [string]$User = "root",
    [string]$Scratch = "duotodo_migration_check",
    [string]$Mysql = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path $Mysql)) {
    throw "找不到 mysql 客户端：$Mysql（用 -Mysql 指定路径）"
}

$migrationDir = Join-Path $PSScriptRoot "..\src\main\resources\db\migration"
$files = Get-ChildItem $migrationDir -Filter "V*.sql" |
    Sort-Object { [int]($_.Name -replace '^V(\d+).*', '$1') }

if ($files.Count -eq 0) {
    throw "没有找到迁移文件：$migrationDir"
}

$secure = Read-Host "MySQL 密码（$User）" -AsSecureString
$env:MYSQL_PWD = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
    [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))

function Invoke-MySql([string]$database, [string]$sql) {
    & $Mysql -u $User --default-character-set=utf8mb4 --database $database -e $sql
    if ($LASTEXITCODE -ne 0) {
        throw "mysql 执行失败 (exit $LASTEXITCODE)"
    }
}

try {
    Invoke-MySql "mysql" "DROP DATABASE IF EXISTS ``$Scratch``"
    Invoke-MySql "mysql" "CREATE DATABASE ``$Scratch`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci"
    "临时库已建：$Scratch"

    foreach ($file in $files) {
        $posix = $file.FullName -replace '\\', '/'
        Write-Host ("applying {0} ... " -f $file.Name) -NoNewline
        # 用 source 而不是管道：文件里有中文注释，管道会被控制台编码破坏
        Invoke-MySql $Scratch "source `"$posix`""
        Write-Host "ok"
    }

    "全部迁移通过（$($files.Count) 个）"
}
catch {
    Write-Host ""
    Write-Host "失败：$($_.Exception.Message)" -ForegroundColor Red
    Write-Host "刚才那一条就是问题所在 —— 修好迁移文件再跑一次这个脚本。" -ForegroundColor Yellow
}
finally {
    Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
    try {
        Invoke-MySql "mysql" "DROP DATABASE IF EXISTS ``$Scratch``"
        "临时库已删除：$Scratch"
    }
    catch {
        Write-Host "临时库没删掉，手动执行：DROP DATABASE $Scratch;" -ForegroundColor Yellow
    }
}
