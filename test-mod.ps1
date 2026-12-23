param(
    [ValidateRange(1, 86400)]
    [int]$TimeoutSeconds = 180,
    [ValidateSet("fabric", "forge")]
    [string]$Loader = "fabric",
    [switch]$Isolated,
    [switch]$Dedicated,
    [switch]$ServerTest,
    [string]$ServerLevelName = "Bench",
    [switch]$AcceptEula
)

Set-Location -LiteralPath $PSScriptRoot
function Stop-MinecraftClient($Wrapper) {
    # Le client utilise un daemon Gradle a usage unique, enfant du wrapper.
    if (-not $Wrapper.HasExited) {
        taskkill.exe /F /T /PID $Wrapper.Id | Out-Null
        if ($LASTEXITCODE -ne 0 -and -not $Wrapper.HasExited) {
            throw "Impossible de fermer le client de test."
        }
    }
}

if ($ServerTest) {
    if (-not $AcceptEula) { throw "Read https://aka.ms/MinecraftEULA and supply -AcceptEula only if you agree." }
    & "$PSScriptRoot/tools/test-server.ps1" -Loader $Loader -TimeoutSeconds $TimeoutSeconds -LevelName $ServerLevelName -AcceptEula
    exit $LASTEXITCODE
}
if ($Dedicated) {
    if (-not $AcceptEula) { throw "Read https://aka.ms/MinecraftEULA and supply -AcceptEula only if you agree." }
    & "$PSScriptRoot/tools/test-dedicated.ps1" -Loader $Loader -TimeoutSeconds $TimeoutSeconds -AcceptEula
    exit $LASTEXITCODE
}
$Task = ":${Loader}:runClient"
$LogPath = "$Loader\run\logs\latest.log"
$Extra = ""
if ($Isolated) {
    $Folder = "build/smoke-$([guid]::NewGuid().ToString('N'))"
    $Run = "$Loader/$Folder"
    New-Item -ItemType Directory -Path "$Run/saves/Smoke" -Force | Out-Null
    Copy-Item -LiteralPath "fabric/run/saves/TestIA/level.dat" -Destination "$Run/saves/Smoke" -ErrorAction Stop
    @("pauseOnLostFocus:false","renderDistance:5","simulationDistance:5","maxFps:60","onboardAccessibility:false") | Set-Content "$Run/options.txt" -Encoding ASCII
    $Extra = "-PmarioSmoke=$Folder"
    $LogPath = "$Run/logs/latest.log"
}
Write-Host "=== [1/2] Compilation rapide du code (Java/Kotlin) ==="
.\gradlew.bat classes --console=plain
if ($LASTEXITCODE -ne 0) {
    Write-Host "STATUT: ECHEC_COMPILATION - Le code ou la configuration Gradle a echoue ci-dessus."
    exit 1
}

if (Test-Path $LogPath) { Move-Item -LiteralPath $LogPath -Destination "$LogPath.$([DateTime]::UtcNow.Ticks).bak" -ErrorAction Stop }
$GradleOut = "build\gradle-$Loader-run.log"
$GradleErr = "build\gradle-$Loader-err.log"
New-Item -ItemType Directory -Force -Path "build" | Out-Null

Write-Host "=== [2/2] Lancement de Minecraft ($Task) ==="
$Process = Start-Process -FilePath ".\gradlew.bat" -ArgumentList "$Task $Extra --no-daemon --console=plain" -RedirectStandardOutput $GradleOut -RedirectStandardError $GradleErr -PassThru -WindowStyle Hidden

$Elapsed = 0
while (-not $Process.HasExited -and $Elapsed -lt $TimeoutSeconds) {
    Start-Sleep -Seconds 2
    $Elapsed += 2

    if (Test-Path $LogPath) {
        $LogContent = Get-Content $LogPath -Raw -ErrorAction SilentlyContinue

        # Cas 1 : Crash en plein chargement de Minecraft
        if ($LogContent -match "Minecraft Crash Report|This crash report has been saved|Reported exception thrown|FAILED TO LOAD MOD|Exception caught during firing event|Mixin apply failed") {
            Write-Host "STATUT: CRASH_DETECTE - Le mod a fait planter Minecraft !"
            Stop-MinecraftClient $Process
            Get-Content $LogPath -Tail 70
            exit 1
        }

        # Cas 2A : Un test de mecanique en jeu (AutoTest) est termine !
     if ($LogContent -match "\[AUTOTEST_SUCCES\]") {
         Write-Host "Scenario en jeu reussi ! Fermeture dans 3 secondes..."
         Start-Sleep -Seconds 3
         Stop-MinecraftClient $Process
         Get-Content $LogPath | Select-String -Pattern "AUTOTEST"
         if (Select-String -Path $LogPath -Pattern "Reported exception thrown|This crash report has been saved|Unable to load model|Missing texture|JsonSyntaxException|GeckoLib.*Error" -Quiet) {
             Write-Host "STATUT: ERREUR_ASSETS - Voir $LogPath"
             exit 1
         }
         Write-Host "STATUT: VALIDATION_OK - Le scenario en jeu a ete valide !"
         exit 0
     }
     if ($LogContent -match "\[AUTOTEST_ECHEC\]") {
         Write-Host "STATUT: ECHEC_SCENARIO - La mecanique en jeu a echoue :"
         Stop-MinecraftClient $Process
         Get-Content $LogPath | Select-String -Pattern "AUTOTEST|mario_overworld" | Select-Object -Last 50
         exit 1
     }

     # Cas 2B : Chargement du monde termine (connexion du joueur) si aucun AutoTest n'est actif
     $HasAutoTest = [bool](Get-ChildItem common/src/main/java -Recurse -Filter "*AutoTest*.java" | Select-Object -First 1)
     if (-not $HasAutoTest -and ($LogContent -match "logged in with entity id") -and ($LogContent -notmatch "\[AUTOTEST_START\]")) {
         Write-Host "Monde charge avec succes ! Verification visuelle (5s)..."
         Start-Sleep -Seconds 5
         $Errors = Get-Content $LogPath | Select-String -Pattern "Unable to load model|Missing texture|FileNotFoundException|JsonSyntaxException|GeckoLib.*Error"
         Stop-MinecraftClient $Process
         if ($Errors) {
             Write-Host "STATUT: ERREUR_ASSETS - Ressources cassees :"
             $Errors | ForEach-Object { Write-Host $_.Line }
             exit 1
         }
         Write-Host "STATUT: VALIDATION_OK - Monde charge sans erreur !"
         exit 0
     }
    }
}

if ($Process.HasExited -and $Process.ExitCode -ne 0) {
    Write-Host "STATUT: ECHEC_GRADLE - Le lancement Gradle a plante avant d'ouvrir Minecraft :"
    Stop-MinecraftClient $Process
    if (Test-Path $GradleErr) { Get-Content $GradleErr -Tail 40 }
    if (Test-Path $GradleOut) { Get-Content $GradleOut -Tail 30 }
    exit 1
}

Write-Host "STATUT: TIMEOUT - Le chargement a depasse $TimeoutSeconds secondes."
Stop-MinecraftClient $Process
exit 1
