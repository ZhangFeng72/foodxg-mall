# Render 一键部署脚本（调用 Render Public API）
#
# 用法：先在同目录或环境变量里准备好配置，再执行
#   $env:RENDER_API_KEY = 'rnd_xxx'
#   $env:SKY_DATASOURCE_URL = 'jdbc:mysql://<host>:4000/sky_take_out?...'
#   $env:SKY_DATASOURCE_USERNAME = '<tidb user>'
#   $env:SKY_DATASOURCE_PASSWORD = '<tidb password>'
#   powershell -ExecutionPolicy Bypass -File .\deploy\render-deploy.ps1
#
# 说明：
# - 幂等：已存在同名服务时只更新环境变量并触发一次部署，不会重复创建。
# - JWT 密钥使用 generateValue，由 Render 生成并持久保存，仓库与本脚本都不落地明文。
# - 只读输出部署状态，失败时打印 Render 返回的错误信息。

[CmdletBinding()]
param(
    [Parameter(Mandatory = $false)][string]$ApiKey = $env:RENDER_API_KEY,
    [Parameter(Mandatory = $false)][string]$ServiceName = 'foodxg-mall',
    [Parameter(Mandatory = $false)][string]$Repo = 'https://github.com/ZhangFeng72/foodxg-mall',
    [Parameter(Mandatory = $false)][string]$Branch = 'master',
    [Parameter(Mandatory = $false)][string]$Region = 'singapore',
    [Parameter(Mandatory = $false)][string]$Plan = 'free',
    [Parameter(Mandatory = $false)][int]$TimeoutMinutes = 25,
    [Parameter(Mandatory = $false)][switch]$NoWait
)

$ErrorActionPreference = 'Stop'
$api = 'https://api.render.com/v1'

function Fail($msg) {
    Write-Host "✗ $msg" -ForegroundColor Red
    exit 1
}

if (-not $ApiKey) { Fail '缺少 Render API Key（-ApiKey 或环境变量 RENDER_API_KEY）' }
if (-not $env:SKY_DATASOURCE_URL) { Fail '缺少环境变量 SKY_DATASOURCE_URL' }
if (-not $env:SKY_DATASOURCE_USERNAME) { Fail '缺少环境变量 SKY_DATASOURCE_USERNAME' }
if (-not $env:SKY_DATASOURCE_PASSWORD) { Fail '缺少环境变量 SKY_DATASOURCE_PASSWORD' }

$headers = @{
    Authorization  = "Bearer $ApiKey"
    Accept         = 'application/json'
    'Content-Type' = 'application/json'
}

function Invoke-Render {
    param([string]$Method, [string]$Path, $Body)
    $params = @{
        Uri         = "$api$Path"
        Method      = $Method
        Headers     = $headers
        TimeoutSec  = 60
        ErrorAction = 'Stop'
    }
    if ($null -ne $Body) { $params.Body = ($Body | ConvertTo-Json -Depth 10 -Compress) }
    try {
        return Invoke-RestMethod @params
    } catch {
        $detail = $_.ErrorDetails.Message
        Fail "$Method $Path 失败：HTTP $($_.Exception.Response.StatusCode.value__) $detail"
    }
}

# 1) 取 workspace（owner）
Write-Host '→ 读取 Render workspace...'
$owners = Invoke-Render GET '/owners?limit=20'
if (-not $owners -or $owners.Count -eq 0) { Fail '该 API Key 下没有任何 workspace' }
$ownerId = $owners[0].owner.id
Write-Host "  ownerId = $ownerId ($($owners[0].owner.name))"

# 2) 是否已存在同名服务
Write-Host "→ 查找服务 $ServiceName ..."
$existing = $null
$services = Invoke-Render GET "/services?limit=100"
foreach ($item in $services) {
    if ($item.service.name -eq $ServiceName) { $existing = $item.service; break }
}

$envVars = @(
    @{ key = 'SPRING_PROFILES_ACTIVE'; value = 'prod' },
    @{ key = 'SKY_WEB_ROOT'; value = '/app/web/' },
    @{ key = 'TZ'; value = 'Asia/Shanghai' },
    # 公开演示用免微信登录；正式运营必须改成 false
    @{ key = 'SKY_DEV_LOGIN_ENABLED'; value = 'true' },
    @{ key = 'SKY_CORS_ALLOWED_ORIGINS'; value = '*' },
    @{ key = 'SKY_JWT_ADMIN_SECRET_KEY'; generateValue = $true },
    @{ key = 'SKY_JWT_USER_SECRET_KEY'; generateValue = $true },
    @{ key = 'SKY_DATASOURCE_URL'; value = $env:SKY_DATASOURCE_URL },
    @{ key = 'SKY_DATASOURCE_USERNAME'; value = $env:SKY_DATASOURCE_USERNAME },
    @{ key = 'SKY_DATASOURCE_PASSWORD'; value = $env:SKY_DATASOURCE_PASSWORD }
)

if ($existing) {
    Write-Host "  已存在：$($existing.id)"
    $serviceId = $existing.id

    # 3a) 更新环境变量
    # 注意：PUT /env-vars 是「整体替换」语义——请求里没带的 key 会被删除。
    # 因此必须先读出当前所有变量，把本次要更新的 key 覆盖进去，其余（尤其是
    # generateValue 生成的 JWT 密钥）原样带回去，否则会把密钥清空。
    Write-Host '→ 更新环境变量（保留未在本次更新范围内的项，例如 JWT 密钥）...'
    $merged = [ordered]@{}
    foreach ($v in (Invoke-Render GET "/services/$serviceId/env-vars")) {
        if ($v.envVar -and $v.envVar.key) { $merged[$v.envVar.key] = $v.envVar.value }
    }
    foreach ($nv in $envVars) {
        if ($nv.ContainsKey('generateValue')) {
            # 已生成过的密钥不能被 generateValue 覆盖（会重新生成导致全部令牌失效），
            # 只有原本不存在时才需要生成
            if (-not $merged.Contains($nv.key)) {
                $merged[$nv.key] = [System.Guid]::NewGuid().ToString('N') + [System.Guid]::NewGuid().ToString('N')
            }
        } else {
            $merged[$nv.key] = $nv.value
        }
    }
    $updateVars = @()
    foreach ($k in $merged.Keys) { $updateVars += @{ key = $k; value = $merged[$k] } }
    Invoke-Render PUT "/services/$serviceId/env-vars" $updateVars | Out-Null
} else {
    Write-Host '→ 创建 Web Service（docker，首次构建约 6~10 分钟）...'
    $body = @{
        type        = 'web_service'
        name        = $ServiceName
        ownerId     = $ownerId
        repo        = $Repo
        branch      = $Branch
        autoDeployTrigger = 'commit'
        envVars     = $envVars
        serviceDetails = @{
            runtime         = 'docker'
            plan            = $Plan
            region          = $Region
            healthCheckPath = '/healthz'
            envSpecificDetails = @{
                dockerfilePath = './Dockerfile'
                dockerContext  = '.'
            }
        }
    }
    $created = Invoke-Render POST '/services' $body
    $serviceId = $created.service.id
    Write-Host "  已创建：$serviceId  部署任务：$($created.deployId)"
}

# 4) 触发部署（新建服务已自动开始，此处只对已存在服务补一次）
if ($existing) {
    Write-Host '→ 触发部署...'
    $deploy = Invoke-Render POST "/services/$serviceId/deploys" @{ clearCache = 'do_not_clear' }
    $deployId = $deploy.id
} else {
    $deployId = $created.deployId
}

# 5) 轮询部署状态
if ($NoWait) {
    Write-Host "→ 已提交部署，未等待。部署 id：$deployId"
} else {
    Write-Host '→ 等待部署完成（Ctrl+C 可中断，部署会在云端继续）...'
    $deadline = (Get-Date).AddMinutes($TimeoutMinutes)
    $last = ''
    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Seconds 20
        try {
            $d = Invoke-Render GET "/services/$serviceId/deploys/$deployId"
            $status = $d.status
        } catch {
            continue
        }
        if ($status -ne $last) {
            Write-Host "  [$((Get-Date).ToString('HH:mm:ss'))] $status"
            $last = $status
        }
        if ($status -eq 'live') { break }
        if ($status -in @('build_failed', 'update_failed', 'canceled', 'pre_deploy_failed')) {
            Fail "部署失败：$status（在 Render 控制台 Logs 查看原因）"
        }
    }
    if ($last -ne 'live') { Fail "等待超时，最后状态：$last" }
}

# 6) 输出地址并验证健康检查
$svc = Invoke-Render GET "/services/$serviceId"
$url = $svc.serviceDetails.url
if (-not $url -and $svc.service.slug) { $url = "https://$($svc.service.slug).onrender.com" }
Write-Host ""
Write-Host "✓ 服务地址：$url" -ForegroundColor Green

if ($url -and -not $NoWait) {
    Write-Host '→ 验证健康检查 /healthz ...'
    $ok = $false
    for ($i = 0; $i -lt 20; $i++) {
        try {
            $r = Invoke-WebRequest "$url/healthz" -UseBasicParsing -TimeoutSec 30
            if ($r.StatusCode -eq 200) {
                Write-Host "  $($r.Content)" -ForegroundColor Green
                $ok = $true
                break
            }
        } catch { Start-Sleep -Seconds 10 }
    }
    if (-not $ok) { Write-Host '  ⚠ 健康检查暂未通过（免费实例冷启动约需 30~60 秒，可稍后手动访问 /healthz）' -ForegroundColor Yellow }

    foreach ($path in '/', '/admin-ui/', '/h5/', '/doc.html') {
        try {
            $r = Invoke-WebRequest "$url$path" -UseBasicParsing -TimeoutSec 30
            Write-Host ("  {0,-12} {1}" -f $path, $r.StatusCode)
        } catch {
            Write-Host ("  {0,-12} ERR {1}" -f $path, $_.Exception.Response.StatusCode.value__) -ForegroundColor Yellow
        }
    }
}
