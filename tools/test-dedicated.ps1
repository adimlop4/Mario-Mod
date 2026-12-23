param(
    [ValidateSet("fabric","forge")][string]$Loader,
    [int]$TimeoutSeconds,
    [switch]$AcceptEula
)
if (-not $AcceptEula) { throw "Minecraft EULA acceptance required." }
Set-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
$ErrorActionPreference = 'Stop'
$folder = "build/peers-$([guid]::NewGuid().ToString('N'))"
$root = "$Loader/$folder"
$portProbe = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
$portProbe.Start()
$port = $portProbe.LocalEndpoint.Port
$portProbe.Stop()
New-Item -ItemType Directory -Path "$root/server" -Force | Out-Null
"eula=true" | Set-Content "$root/server/eula.txt" -Encoding ASCII
@("server-ip=127.0.0.1","server-port=$port","online-mode=false","max-players=2",
    "level-name=Smoke","level-type=minecraft:flat","spawn-protection=0",
    "simulation-distance=4","view-distance=4","enable-status=true") |
    Set-Content "$root/server/server.properties" -Encoding ASCII
Write-Host "Local test on 127.0.0.1:$port in $root"
$jobs = @()
function Start-LocalTestProcess([string]$name, [string]$task) {
    New-Item -ItemType File -Path "$root/$name.in" -Force | Out-Null
    Start-Process -FilePath ".\gradlew.bat" -ArgumentList "$task --offline --no-daemon --console=plain -Dorg.gradle.jvmargs=-Xmx1G" -PassThru -WindowStyle Hidden -RedirectStandardInput "$root/$name.in" -RedirectStandardOutput "$root/$name.log" -RedirectStandardError "$root/$name.err"
}
try {
    $jobs += Start-LocalTestProcess server ":${Loader}:runServer -PmarioServer=$folder/server"
    $deadline = [DateTime]::UtcNow.AddSeconds($TimeoutSeconds)
    $instrumented = Test-Path "common/src/main/java/net/mario/mario_overworld/TourAutoTest.java"
    $bothJoined = $null
    while ([DateTime]::UtcNow -lt $deadline) {
        Start-Sleep -Seconds 2
        $log = Get-Content "$root/server.log" -Raw -ErrorAction SilentlyContinue
        if ($null -eq $log) { $log = '' }
        if ($log -match '\[AUTOTEST_ECHEC\]|Encountered an unexpected exception|UUID of added entity already exists: GoombaEntity|Peer[12] lost connection') { throw 'Server scenario failed' }
        $joined = [regex]::Matches([string]$log, 'logged in with entity id').Count
        if ($null -eq $bothJoined -and $log -match 'Peer1 joined the game' -and $log -match 'Peer2 joined the game') {
            $bothJoined = [DateTime]::UtcNow
        }
        if ($null -ne $bothJoined -and ($log -match '\[AUTOTEST_SUCCES\]' -or
                (-not $instrumented -and [DateTime]::UtcNow -ge $bothJoined.AddSeconds(5)))) {
            Get-Content "$root/server.log" | Select-String 'AUTOTEST|logged in with entity id'
            Write-Host "STATUT: VALIDATION_OK - Dedicated $Loader"
            exit 0
        }
        foreach ($job in $jobs) {
            if ($job.HasExited) { throw "Process exited early ($($job.ExitCode))" }
        }
        if (($jobs.Count -eq 1 -and $log -match 'Done \(') -or ($jobs.Count -eq 2 -and $joined -eq 1)) {
            $peer = "Peer$($jobs.Count)"
            New-Item -ItemType Directory -Path "$root/$peer" | Out-Null
            @("pauseOnLostFocus:false","renderDistance:4","maxFps:30","onboardAccessibility:false","tutorialStep:none") |
                Set-Content "$root/$peer/options.txt" -Encoding ASCII
            $jobs += Start-LocalTestProcess $peer ":${Loader}:runClient -PmarioPeer=$folder/$peer -PmarioName=$peer -PmarioPort=$port"
        }
    }
    throw "Timeout after $TimeoutSeconds seconds"
} catch {
    Get-ChildItem "$root/*.err","$root/*.log" | ForEach-Object { Get-Content $_.FullName -Tail 10 }
    Write-Host "STATUT: ECHEC_SCENARIO - $_"
    exit 1
} finally {
    foreach ($job in $jobs) {
        if (-not $job.HasExited) { taskkill.exe /F /T /PID $job.Id | Out-Null }
    }
}
