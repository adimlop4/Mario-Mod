param(
    [ValidateSet("fabric", "forge")]
    [string]$Loader = "fabric",
    [ValidateRange(30, 1800)]
    [int]$TimeoutSeconds = 240,
    [string]$LevelName = "Bench",
    [switch]$AcceptEula
)
if (-not $AcceptEula) { throw "Minecraft EULA acceptance required. Read https://aka.ms/MinecraftEULA and supply -AcceptEula only if you agree." }
Set-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
$ErrorActionPreference = 'Stop'
$folder = "build/bench-$([guid]::NewGuid().ToString('N'))"
$root = "$Loader/$folder"
$portProbe = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
$portProbe.Start()
$port = $portProbe.LocalEndpoint.Port
$portProbe.Stop()
New-Item -ItemType Directory -Path "$root/server" -Force | Out-Null
"eula=true" | Set-Content "$root/server/eula.txt" -Encoding ASCII
@(
    "server-ip=127.0.0.1",
    "server-port=$port",
    "online-mode=false",
    "max-players=2",
    "level-name=$LevelName",
    "level-type=minecraft:flat",
    "spawn-protection=0",
    "simulation-distance=6",
    "view-distance=6",
    "enable-status=false",
    "generate-structures=false",
    "spawn-monsters=true",
    "spawn-animals=false",
    "spawn-npcs=true"
) | Set-Content "$root/server/server.properties" -Encoding ASCII
Write-Host "Headless server test ($LevelName) on 127.0.0.1:$port in $root"
$job = $null
try {
    $job = Start-Process -FilePath ".\gradlew.bat" `
        -ArgumentList ":${Loader}:runServer -PmarioServer=$folder/server --offline --no-daemon --console=plain" `
        -PassThru -WindowStyle Hidden `
        -RedirectStandardOutput "$root/server.log" `
        -RedirectStandardError "$root/server.err"
    $deadline = [DateTime]::UtcNow.AddSeconds($TimeoutSeconds)
    while ([DateTime]::UtcNow -lt $deadline) {
        Start-Sleep -Seconds 2
        $log = Get-Content "$root/server.log" -Raw -ErrorAction SilentlyContinue
        if ($log -match '\[AUTOTEST_ECHEC\]|Encountered an unexpected exception|Failed to start the minecraft server|Minecraft Crash Report|FAILED TO LOAD MOD|Mixin apply failed') {
            Get-Content "$root/server.log" | Select-String 'AUTOTEST|ERROR|Exception|Caused by' | Select-Object -Last 60
            Write-Host "STATUT: ECHEC_SCENARIO - Server test failed ($root/server.log)"
            exit 1
        }
        if ($log -match '\[AUTOTEST_SUCCES\]') {
            Get-Content "$root/server.log" | Select-String 'AUTOTEST'
            Write-Host "STATUT: VALIDATION_OK - ServerTest $Loader ($root/server.log)"
            exit 0
        }
        if ($job.HasExited) {
            if (Test-Path "$root/server.err") { Get-Content "$root/server.err" -Tail 30 }
            if (Test-Path "$root/server.log") { Get-Content "$root/server.log" -Tail 40 }
            Write-Host "STATUT: ECHEC_GRADLE - Server exited early ($($job.ExitCode))"
            exit 1
        }
    }
    if (Test-Path "$root/server.log") { Get-Content "$root/server.log" -Tail 40 }
    Write-Host "STATUT: TIMEOUT - Server test exceeded $TimeoutSeconds seconds"
    exit 1
} finally {
    if ($null -ne $job -and -not $job.HasExited) {
        taskkill.exe /F /T /PID $job.Id | Out-Null
    }
}
