# Windows-only test for the LiteDoge wallet package.
#
# Run this in a Windows VM, not on a machine with a wallet you care about.
# The test starts the node with the package data folder. It does not send coins.
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File .\test-wallet-vm.ps1 `
#       -PackageDir C:\LiteDoge

[CmdletBinding()]
param(
    [string]$PackageDir = (Join-Path $PSScriptRoot "..\..\dist\LiteDoge-Windows-x64")
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$script:walletProcess = $null
$script:nodeProcess = $null
$script:webProcess = $null
$script:configPath = $null

function Fail([string]$Message) {
    throw "FAIL: $Message"
}

function Stop-ProcessSafe($Process) {
    if ($null -eq $Process) { return }
    try {
        if (-not $Process.HasExited) {
            $Process.Kill()
            [void]$Process.WaitForExit(5000)
        }
    } catch { }
}

function Read-RpcConfig([string]$Path) {
    $values = @{}
    if (-not (Test-Path -LiteralPath $Path)) { return $values }
    foreach ($line in Get-Content -LiteralPath $Path) {
        $text = $line.Trim()
        if ($text.Length -eq 0 -or $text.StartsWith("#")) { continue }
        $eq = $text.IndexOf("=")
        if ($eq -lt 1) { continue }
        $key = $text.Substring(0, $eq).Trim()
        $value = $text.Substring($eq + 1).Trim()
        if ($value.Length -ge 2 -and $value.StartsWith('"') -and $value.EndsWith('"')) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        $values[$key] = $value
    }
    return $values
}

function Invoke-WalletRpc([string]$Method, [object[]]$Params) {
    $config = Read-RpcConfig $script:configPath
    if (-not $config.ContainsKey("rpcpassword")) {
        throw "RPC password is missing from $($script:configPath)"
    }
    $user = ""
    if ($config.ContainsKey("rpcuser")) { $user = $config["rpcuser"] }
    $port = 17015
    if ($config.ContainsKey("rpcport")) { $port = [int]$config["rpcport"] }
    $pair = "${user}:$($config["rpcpassword"])"
    $auth = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($pair))
    $body = @{
        jsonrpc = "1.0"
        id = "wallet-vm-test"
        method = $Method
        params = $Params
    } | ConvertTo-Json -Compress
    Invoke-RestMethod -Uri "http://127.0.0.1:$port/" -Method Post `
        -Headers @{ Authorization = "Basic $auth" } `
        -ContentType "application/json" -Body $body -TimeoutSec 5
}

$package = (Resolve-Path -LiteralPath $PackageDir).Path
$wallet = Join-Path $package "litedoge-wallet.exe"
$node = Join-Path $package "litedoged.exe"
$web = Join-Path $package "litedoge-web.exe"
$webPage = Join-Path $package "web\index.html"
$appData = [Environment]::GetFolderPath("ApplicationData")
$dataDir = Join-Path $appData "LiteDoge"
$script:configPath = Join-Path $dataDir "litedoge.conf"
$backup = "$($script:configPath).vm-test-backup"

try {
    if (-not (Test-Path -LiteralPath $wallet)) { Fail "missing $wallet" }
    if (-not (Test-Path -LiteralPath $node)) { Fail "missing $node" }
    if (-not (Test-Path -LiteralPath $web)) { Fail "missing $web" }
    if (-not (Test-Path -LiteralPath $webPage)) { Fail "missing $webPage" }

    New-Item -ItemType Directory -Force -Path $dataDir | Out-Null
    if (Test-Path -LiteralPath $script:configPath) {
        Copy-Item -LiteralPath $script:configPath -Destination $backup -Force
    }
    Remove-Item -LiteralPath $script:configPath -Force -ErrorAction SilentlyContinue

    $selfTest = Start-Process -FilePath $wallet -ArgumentList "--self-test" `
        -WorkingDirectory $package -Wait -PassThru
    if ($selfTest.ExitCode -ne 0) {
        Fail "wallet --self-test returned $($selfTest.ExitCode)"
    }

    $guiTest = Start-Process -FilePath $wallet -ArgumentList "--self-test-gui" `
        -WorkingDirectory $package -Wait -PassThru
    if ($guiTest.ExitCode -ne 0) {
        Fail "wallet --self-test-gui returned $($guiTest.ExitCode)"
    }

    $script:walletProcess = Start-Process -FilePath $wallet `
        -WorkingDirectory $package -PassThru
    $deadline = (Get-Date).AddSeconds(20)
    while ((Get-Date) -lt $deadline -and
           -not (Test-Path -LiteralPath $script:configPath)) {
        Start-Sleep -Milliseconds 500
    }
    if (-not (Test-Path -LiteralPath $script:configPath)) {
        Fail "wallet did not create litedoge.conf"
    }
    $config = Read-RpcConfig $script:configPath
    if (-not $config.ContainsKey("rpcpassword") -or
        [string]::IsNullOrWhiteSpace($config["rpcpassword"]) -or
        $config["rpcpassword"] -eq "CHANGE_THIS_PASSWORD") {
        Fail "wallet created an invalid rpcpassword"
    }
    Start-Sleep -Seconds 2
    if ($script:walletProcess.HasExited) {
        Fail "wallet exited during the first-run test"
    }
    Stop-ProcessSafe $script:walletProcess
    $script:walletProcess = $null

    $script:nodeProcess = Start-Process -FilePath $node -ArgumentList "-server" `
        -WorkingDirectory $package -WindowStyle Hidden -PassThru
    $deadline = (Get-Date).AddSeconds(120)
    $chain = $null
    while ((Get-Date) -lt $deadline) {
        try {
            $chain = Invoke-WalletRpc "getblockchaininfo" @()
            break
        } catch {
            Start-Sleep -Seconds 1
        }
    }
    if ($null -eq $chain) { Fail "node did not answer getblockchaininfo" }
    if ($null -eq $chain.result) { Fail "node returned no getblockchaininfo result" }
    Start-Sleep -Seconds 2
    if ($script:nodeProcess.HasExited) { Fail "node exited during the RPC test" }
    Write-Host "getblockchaininfo: blocks=$($chain.result.blocks)"

    # Start the wallet again with the node running. The wallet must create or
    # load its wallet, then use only the modern RPC calls.
    $script:walletProcess = Start-Process -FilePath $wallet `
        -WorkingDirectory $package -PassThru
    $deadline = (Get-Date).AddSeconds(30)
    $wallets = $null
    while ((Get-Date) -lt $deadline) {
        if ($script:walletProcess.HasExited) { Fail "wallet exited during the connected test" }
        try {
            $wallets = Invoke-WalletRpc "listwallets" @()
            if ($null -ne $wallets.result -and @($wallets.result).Count -gt 0) { break }
        } catch { }
        Start-Sleep -Milliseconds 500
    }
    if ($null -eq $wallets -or $null -eq $wallets.result -or @($wallets.result).Count -eq 0) {
        Fail "wallet did not create or load a node wallet"
    }
    Stop-ProcessSafe $script:walletProcess
    $script:walletProcess = $null

    $walletInfo = Invoke-WalletRpc "getwalletinfo" @()
    if ($null -eq $walletInfo.result) { Fail "node returned no getwalletinfo result" }
    $address = Invoke-WalletRpc "getnewaddress" @("", "legacy")
    if ([string]::IsNullOrWhiteSpace($address.result)) { Fail "node returned no address" }
    $minting = Invoke-WalletRpc "listminting" @()
    if ($null -eq $minting.result) { Fail "node returned no listminting result" }
    $transactions = Invoke-WalletRpc "listtransactions" @("*", 50)
    if ($null -eq $transactions.result) { Fail "node returned no listtransactions result" }

    $walletBackup = Join-Path $package "wallet-test-backup.dat"
    Remove-Item -LiteralPath $walletBackup -Force -ErrorAction SilentlyContinue
    Invoke-WalletRpc "backupwallet" @($walletBackup) | Out-Null
    if (-not (Test-Path -LiteralPath $walletBackup)) { Fail "backupwallet did not create a file" }
    Remove-Item -LiteralPath $walletBackup -Force -ErrorAction SilentlyContinue

    # Windows web wallet: page, health, RPC proxy, wallet check, and backup.
    $script:webProcess = Start-Process -FilePath $web `
        -ArgumentList @("--port", "8089", "--web-dir", (Join-Path $package "web")) `
        -WorkingDirectory $package -WindowStyle Hidden -PassThru
    $deadline = (Get-Date).AddSeconds(30)
    $webChain = $null
    $page = $null
    while ((Get-Date) -lt $deadline) {
        if ($script:webProcess.HasExited) { Fail "web wallet exited during the test" }
        try {
            $page = Invoke-WebRequest -Uri "http://127.0.0.1:8089/" `
                -UseBasicParsing -TimeoutSec 5
            $webBody = @{
                jsonrpc = "1.0"
                id = "web-vm-test"
                method = "getblockchaininfo"
                params = @()
            } | ConvertTo-Json -Compress
            $webChain = Invoke-RestMethod -Uri "http://127.0.0.1:8089/rpc" `
                -Method Post -ContentType "application/json" -Body $webBody -TimeoutSec 5
            break
        } catch {
            $webChain = $null
            Start-Sleep -Seconds 1
        }
    }
    if ($null -eq $webChain -or $null -eq $webChain.result) {
        Fail "web wallet did not answer RPC"
    }
    if ($null -eq $page -or $page.Content -notmatch "LiteDoge Wallet") {
        Fail "web page is missing its title"
    }
    $health = Invoke-RestMethod -Uri "http://127.0.0.1:8089/health" -TimeoutSec 5
    if (-not $health.ok) { Fail "web health check failed" }
    $ensured = Invoke-RestMethod -Uri "http://127.0.0.1:8089/ensure-wallet" `
        -Method Post -TimeoutSec 10
    if (-not $ensured.result) { Fail "web wallet did not load a wallet" }
    $webBackup = Invoke-RestMethod -Uri "http://127.0.0.1:8089/backup" `
        -Method Post -TimeoutSec 10
    if ([string]::IsNullOrWhiteSpace($webBackup.result)) { Fail "web backup returned no path" }
    if (-not (Test-Path -LiteralPath $webBackup.result)) { Fail "web backup file was not created" }
    Remove-Item -LiteralPath $webBackup.result -Force -ErrorAction SilentlyContinue
    $crossOriginStatus = 0
    try {
        Invoke-WebRequest -Uri "http://127.0.0.1:8089/api/v1/health" `
            -Headers @{ Origin = "http://evil.example" } -UseBasicParsing -TimeoutSec 5 | Out-Null
    } catch {
        if ($null -ne $_.Exception.Response) { $crossOriginStatus = [int]$_.Exception.Response.StatusCode }
    }
    if ($crossOriginStatus -ne 403) { Fail "API accepted a cross-site Origin" }
    $crossRpcStatus = 0
    try {
        Invoke-WebRequest -Uri "http://127.0.0.1:8089/rpc" -Method Post `
            -Headers @{ Origin = "http://evil.example" } -ContentType "application/json" `
            -Body '{"jsonrpc":"1.0","id":"csrf","method":"getblockchaininfo","params":[]}' `
            -UseBasicParsing -TimeoutSec 5 | Out-Null
    } catch {
        if ($null -ne $_.Exception.Response) { $crossRpcStatus = [int]$_.Exception.Response.StatusCode }
    }
    if ($crossRpcStatus -ne 403) { Fail "RPC accepted a cross-site Origin" }
    $sameOrigin = Invoke-RestMethod -Uri "http://127.0.0.1:8089/api/v1/health" `
        -Headers @{ Origin = "http://127.0.0.1:8089" } -TimeoutSec 5
    if (-not $sameOrigin.ok) { Fail "API rejected the local Origin" }
    $apiHealth = Invoke-RestMethod -Uri "http://127.0.0.1:8089/api/v1/health" -TimeoutSec 5
    if (-not $apiHealth.ok) { Fail "API health check failed" }
    $apiStatus = Invoke-RestMethod -Uri "http://127.0.0.1:8089/api/v1/status" -TimeoutSec 10
    if (-not $apiStatus.ok -or $null -eq $apiStatus.result.chain) { Fail "API status failed" }
    $apiSpec = Invoke-RestMethod -Uri "http://127.0.0.1:8089/api/v1/openapi.json" -TimeoutSec 5
    if ($null -eq $apiSpec.paths) { Fail "API OpenAPI file did not load" }
    $asset = Invoke-WebRequest -Uri "http://127.0.0.1:8089/assets/shibe-hero.jpg" `
        -UseBasicParsing -TimeoutSec 5
    if ($asset.RawContentLength -lt 1000) { Fail "shiba artwork did not load" }
    Stop-ProcessSafe $script:webProcess
    $script:webProcess = $null

    try { Invoke-WalletRpc "stop" @() | Out-Null } catch { }
    Start-Sleep -Seconds 2
    Stop-ProcessSafe $script:nodeProcess
    $script:nodeProcess = $null

    Write-Host "PASS: self-tests, first-run config, native wallet, node RPC, web wallet, artwork, API, security, and backup"
}
finally {
    Stop-ProcessSafe $script:walletProcess
    Stop-ProcessSafe $script:webProcess
    Stop-ProcessSafe $script:nodeProcess
    if (Test-Path -LiteralPath $backup) {
        Move-Item -LiteralPath $backup -Destination $script:configPath -Force
    } else {
        Remove-Item -LiteralPath $script:configPath -Force -ErrorAction SilentlyContinue
    }
}
