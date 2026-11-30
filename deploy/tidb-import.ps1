# 把 deploy/init/sky_take_out.sql 导入 TiDB Cloud Serverless（或任意 MySQL 8 / TiDB）
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File .\deploy\tidb-import.ps1 `
#     -DbHost gateway01.ap-southeast-1.prod.aws.tidbcloud.com -Port 4000 `
#     -User 'xxxxxx.root' -Password 'xxxxxxxx'
#
# 说明：
# - TiDB 强制 TLS，脚本固定带 --ssl-mode=REQUIRED。
# - 幂等性由 SQL 自身的 DROP TABLE IF EXISTS 保证；重跑会清空并重建 sky_take_out 库中的表。
# - 导入后自动核对关键表行数，确认种子数据到位。

[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$DbHost,
    [Parameter(Mandatory = $false)][int]$Port = 4000,
    [Parameter(Mandatory = $true)][string]$User,
    [Parameter(Mandatory = $true)][string]$Password,
    [Parameter(Mandatory = $false)][string]$Database = 'sky_take_out',
    [Parameter(Mandatory = $false)][string]$SqlFile,
    [Parameter(Mandatory = $false)][string]$MysqlExe = 'F:\MySQL\mysql-9.7.4-winx64\bin\mysql.exe'
)

$ErrorActionPreference = 'Stop'

if (-not $SqlFile) { $SqlFile = Join-Path (Split-Path $PSScriptRoot -Parent) 'deploy\init\sky_take_out.sql' }

if (-not (Test-Path $MysqlExe)) { Write-Host "✗ 找不到 mysql 客户端：$MysqlExe（用 -MysqlExe 指定）" -ForegroundColor Red; exit 1 }
if (-not (Test-Path $SqlFile)) { Write-Host "✗ 找不到 SQL 文件：$SqlFile" -ForegroundColor Red; exit 1 }

# 密码通过 MYSQL_PWD 传递：
# 1) 不触发 mysql 的 "Using a password on the command line interface can be insecure" 警告
#    （该警告走 stderr，会被 $ErrorActionPreference='Stop' 当成错误中断脚本）
# 2) 密码不会出现在进程命令行里，避免被同机其他进程看到
$env:MYSQL_PWD = $Password
$common = @("--host=$DbHost", "--port=$Port", "--user=$User", '--ssl-mode=REQUIRED', '--default-character-set=utf8mb4')

Write-Host "→ 建库 $Database ..." -ForegroundColor Cyan
$createOut = & $MysqlExe @common -e "CREATE DATABASE IF NOT EXISTS $Database DEFAULT CHARACTER SET utf8mb4;" 2>&1
if ($LASTEXITCODE -ne 0) {
    Write-Host '✗ 建库失败（检查 host/端口/账号密码；TiDB 的 host 与 user 要带集群前缀，Aiven 端口不是 3306）' -ForegroundColor Red
    $createOut | Select-Object -Last 5
    exit 1
}

Write-Host "→ 导入结构与种子数据（文件 $(Split-Path $SqlFile -Leaf)）..." -ForegroundColor Cyan
# PowerShell 不支持 < 重定向，交给 cmd 执行
$cmd = "`"$MysqlExe`" $($common -join ' ') < `"$SqlFile`""
$out = cmd /c $cmd 2>&1
if ($LASTEXITCODE -ne 0) {
    Write-Host '✗ 导入失败：' -ForegroundColor Red
    $out | Select-Object -Last 10
    exit 1
}

Write-Host "→ 核对数据 ..." -ForegroundColor Cyan
# 注意：别名不能用 rows —— 它在 MySQL 8.0+ 是保留字（ERROR 1064）
$check = @"
SELECT 'dish' AS tbl, COUNT(*) AS cnt FROM dish
UNION ALL SELECT 'setmeal', COUNT(*) FROM setmeal
UNION ALL SELECT 'setmeal_dish', COUNT(*) FROM setmeal_dish
UNION ALL SELECT 'category', COUNT(*) FROM category
UNION ALL SELECT 'employee', COUNT(*) FROM employee
UNION ALL SELECT 'orders', COUNT(*) FROM orders
UNION ALL SELECT 'user', COUNT(*) FROM user;
"@
$result = & $MysqlExe @common --database=$Database --batch -e $check 2>&1
$result | ForEach-Object { "  $_" }

$expect = @{ dish = 24; setmeal = 4; setmeal_dish = 13; category = 10; employee = 1 }
$bad = @()
foreach ($line in $result) {
    $cols = $line -split "`t"
    if ($cols.Count -eq 2 -and $expect.ContainsKey($cols[0])) {
        if ([int]$cols[1] -ne $expect[$cols[0]]) { $bad += "$($cols[0]) 期望 $($expect[$cols[0]]) 实际 $($cols[1])" }
    }
}

Write-Host ''
if ($bad.Count -gt 0) {
    Write-Host "✗ 数据不完整：$($bad -join '; ')" -ForegroundColor Red
    exit 1
}
Write-Host '✓ 导入完成，种子数据齐全（24 菜品 / 4 套餐 / 13 套餐菜品 / 10 分类 / 1 管理员）' -ForegroundColor Green
Write-Host '  管理端默认账号：admin / 123456（首次上线后请立即修改）' -ForegroundColor Yellow
