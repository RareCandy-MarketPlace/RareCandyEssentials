param(
    [switch]$SkipServerSmoke,
    [switch]$SkipBuild,
    [int]$BootTimeoutSeconds = 330
)

$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot

$failures = New-Object System.Collections.Generic.List[string]
$smokeDir = Join-Path $repoRoot "run-smoke"
$smokeProc = $null

function Fail-Check([string]$msg) {
    Write-Host "[FAIL] $msg"
    $failures.Add($msg)
}

function Pass-Check([string]$msg) {
    Write-Host "[PASS] $msg"
}

try {
    Write-Host "=== LAYER 1 & 2: GRADLE CLEAN BUILD + JUNIT 5 + REAL REGISTRY TESTS ==="
    if ($SkipBuild) {
        Write-Host "[SKIP] Gradle build skipped via -SkipBuild"
    } else {
        & (Join-Path $repoRoot "gradlew.bat") clean build test --rerun-tasks --console=plain --no-daemon
        if ($LASTEXITCODE -ne 0) {
            Fail-Check "Gradle clean build test failed with exit code $LASTEXITCODE"
            throw "Build failed"
        }
    }

    $xmlFiles = Get-ChildItem -Path (Join-Path $repoRoot "build\test-results\test") -Filter "TEST-*.xml"
    $totalTests = 0
    $failedTests = 0
    $skippedTests = 0
    $realServerTests = 0
    foreach ($f in $xmlFiles) {
        [xml]$doc = Get-Content $f.FullName
        $t = [int]$doc.testsuite.tests
        $totalTests += $t
        $failedTests += [int]$doc.testsuite.failures + [int]$doc.testsuite.errors
        $skippedTests += [int]$doc.testsuite.skipped
        if ($f.Name -match "RealServerCommandAndDefaultsTest") {
            $realServerTests = $t
        }
    }
    if ($failedTests -gt 0) {
        Fail-Check "JUnit 5 failures detected: $failedTests/$totalTests"
    } else {
        Pass-Check "JUnit 5 passed: $totalTests/$totalTests (skipped=$skippedTests, RealServerCommandAndDefaultsTest=$realServerTests)"
    }

    Write-Host "=== LAYER 4A: JARJAR HYGIENE ==="
    $jar = Get-ChildItem -Path (Join-Path $repoRoot "build\libs") -Filter "*.jar" |
        Where-Object { $_.Name -notmatch "-sources\.jar$|-javadoc\.jar$" } |
        Select-Object -First 1
    if ($null -eq $jar) {
        Fail-Check "No built main JAR found in build/libs"
    } else {
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $zip = [System.IO.Compression.ZipFile]::OpenRead($jar.FullName)
        $jarjarCount = ($zip.Entries | Where-Object { $_.FullName -like "META-INF/jarjar/*" }).Count
        $zip.Dispose()
        if ($jarjarCount -ne 0) {
            Fail-Check "Expected 0 META-INF/jarjar entries in $($jar.Name), found $jarjarCount"
        } else {
            Pass-Check "Built JAR clean: $($jar.Name) ($($jar.Length) bytes, 0 META-INF/jarjar entries)"
        }
    }

    Write-Host "=== LAYER 4B: STATIC HYGIENE ==="
    $hygieneIssues = 0
    $codeFiles = @()
    $codeFiles += Get-Item (Join-Path $repoRoot "build.gradle")
    $codeFiles += Get-ChildItem -Path (Join-Path $repoRoot "src\main\java") -Recurse -Filter "*.java"
    $codeFiles += Get-ChildItem -Path (Join-Path $repoRoot "src\test\java") -Recurse -Filter "*.java"
    $codeFiles += Get-Item (Join-Path $repoRoot "scripts\verify-preupload.ps1")

    foreach ($cf in $codeFiles) {
        $text = [System.IO.File]::ReadAllText($cf.FullName)
        for ($i = 0; $i -lt $text.Length; $i++) {
            if ([int]$text[$i] -gt 127) {
                Fail-Check "Non-ASCII char in $($cf.Name) at index $i (code $([int]$text[$i]))"
                $hygieneIssues++
                break
            }
        }
        if ($cf.Extension -eq ".java") {
            if ($text -match 'net\.minecraft\.client\.|Minecraft\.getInstance|@OnlyIn|DistExecutor') {
                Fail-Check "Client-only import detected in $($cf.Name)"
                $hygieneIssues++
            }
            if ($text -match 'catch\s*\([^)]*\)\s*\{\s*\}') {
                Fail-Check "Empty catch block detected in $($cf.Name)"
                $hygieneIssues++
            }
            $stripped = [regex]::Replace($text, '"(?:\\.|[^"\\])*"', '""')
            $matches = [regex]::Matches($stripped, '(?m)(?<!:)//|/\*|\*/')
            foreach ($m in $matches) {
                $ls = $stripped.LastIndexOf("`n", $m.Index) + 1
                $le = $stripped.IndexOf("`n", $m.Index)
                if ($le -lt 0) { $le = $stripped.Length }
                $line = $stripped.Substring($ls, $le - $ls).Trim()
                Fail-Check "Comment token in $($cf.Name): $line"
                $hygieneIssues++
                break
            }
        }
        if ($cf.Extension -eq ".gradle") {
            if ($text -match '(?m)(?<!:)//|/\*|\*/') {
                Fail-Check "Comment token in $($cf.Name)"
                $hygieneIssues++
            }
        }
        if ($cf.Extension -eq ".ps1") {
            $lines = $text -split "`r?`n"
            foreach ($ln in $lines) {
                if ($ln -match '^\s*#' -or $ln -match '\s+#(?![a-zA-Z0-9_])') {
                    Fail-Check "Comment token in $($cf.Name): $ln"
                    $hygieneIssues++
                    break
                }
            }
        }
    }

    $docFiles = @()
    $docFiles += Get-ChildItem -Path (Join-Path $repoRoot "docs") -Filter "*.md"
    $docFiles += Get-Item (Join-Path $repoRoot "README.md")
    if (Test-Path (Join-Path $repoRoot "TESTING.md")) {
        $docFiles += Get-Item (Join-Path $repoRoot "TESTING.md")
    }
    foreach ($df in $docFiles) {
        $text = [System.IO.File]::ReadAllText($df.FullName)
        for ($i = 0; $i -lt $text.Length; $i++) {
            if ([int]$text[$i] -gt 127) {
                Fail-Check "Non-ASCII char in $($df.Name) at index $i (code $([int]$text[$i]))"
                $hygieneIssues++
                break
            }
        }
        $fences = [regex]::Matches($text, '(?s)```.*?```')
        foreach ($fm in $fences) {
            if ($fm.Value -match '(?m)(?<!:)//|/\*|\*/|^\s*#') {
                Fail-Check "Comment token inside Markdown code block in $($df.Name)"
                $hygieneIssues++
                break
            }
        }
    }

    $tomlFiles = Get-ChildItem -Path (Join-Path $repoRoot "src\main\resources\defaults\rarecandyessentials") -Recurse -Filter "*.toml"
    foreach ($tf in $tomlFiles) {
        $text = [System.IO.File]::ReadAllText($tf.FullName)
        for ($i = 0; $i -lt $text.Length; $i++) {
            if ([int]$text[$i] -gt 127) {
                Fail-Check "Non-ASCII char in default TOML $($tf.Name) at index $i"
                $hygieneIssues++
                break
            }
        }
        $tLines = $text -split "`r?`n"
        $hasHeader = $false
        $bannerScan = [Math]::Min(5, $tLines.Count)
        for ($j = 0; $j -lt $bannerScan; $j++) {
            if ($tLines[$j].Trim().StartsWith("#")) {
                $hasHeader = $true
                break
            }
        }
        if (-not $hasHeader) {
            Fail-Check "Missing documentation header banner in default TOML $($tf.Name)"
            $hygieneIssues++
        }
    }

    if ($hygieneIssues -eq 0) {
        Pass-Check "Static hygiene clean across $($codeFiles.Count) code, $($docFiles.Count) doc, and $($tomlFiles.Count) default TOML files"
    }

    Write-Host "=== LAYER 4C: COMMANDS & CONFIGS DOC PARITY ==="
    $commandsDoc = [System.IO.File]::ReadAllText((Join-Path $repoRoot "docs\commands.md"))
    $expectedDocCommands = @(
        "/ess info", "/ess modules", "/ess reload", "/allow", "/unlink",
        "/ipreport", "/namehistory", "/lastuuid", "/kit", "/kits",
        "/rewards", "/daily", "/weekly", "/monthly", "/crate", "/discord"
    )
    $parityMisses = 0
    foreach ($cmd in $expectedDocCommands) {
        if (-not $commandsDoc.Contains($cmd)) {
            Fail-Check "Missing command in docs/commands.md: $cmd"
            $parityMisses++
        }
    }
    $configDoc = [System.IO.File]::ReadAllText((Join-Path $repoRoot "docs\configuration.md"))
    $defaultCfgFiles = Get-ChildItem -Path (Join-Path $repoRoot "src\main\resources\defaults\rarecandyessentials\config") -Filter "*.toml"
    foreach ($dcf in $defaultCfgFiles) {
        if (-not $configDoc.Contains($dcf.Name)) {
            Fail-Check "Missing default config file in docs/configuration.md: $($dcf.Name)"
            $parityMisses++
        }
    }
    if ($parityMisses -eq 0) {
        Pass-Check "Command-to-docs and config-to-docs parity verified ($($expectedDocCommands.Count) commands, $($defaultCfgFiles.Count) config TOMLs)"
    }

    Write-Host "=== LAYER 3: HEADLESS SERVER BOOT & CONSOLE SMOKE TEST ==="
    if ($SkipServerSmoke) {
        Write-Host "[SKIP] Headless server smoke test skipped via -SkipServerSmoke"
    } else {
        if (Test-Path $smokeDir) {
            Remove-Item -Recurse -Force $smokeDir
        }
        New-Item -ItemType Directory -Force -Path $smokeDir | Out-Null
        [System.IO.File]::WriteAllText((Join-Path $smokeDir "eula.txt"), "eula=true`n", [System.Text.Encoding]::ASCII)
        $props = @(
            "level-type=minecraft\:flat",
            "spawn-monsters=false",
            "spawn-animals=false",
            "spawn-npcs=false",
            "generate-structures=false",
            "view-distance=4",
            "simulation-distance=4",
            "online-mode=false",
            "server-port=25575",
            "enable-rcon=false",
            "max-players=4",
            "motd=SmokeTest"
        ) -join "`n"
        [System.IO.File]::WriteAllText((Join-Path $smokeDir "server.properties"), $props + "`n", [System.Text.Encoding]::ASCII)

        $stdoutLog = Join-Path $smokeDir "smoke_stdout.log"
        $stderrLog = Join-Path $smokeDir "smoke_stderr.log"
        $psi = New-Object System.Diagnostics.ProcessStartInfo
        $psi.FileName = "cmd.exe"
        $psi.Arguments = "/c gradlew.bat runServer --no-daemon --console=plain"
        $psi.WorkingDirectory = $repoRoot
        $psi.UseShellExecute = $false
        $psi.RedirectStandardInput = $true
        $psi.RedirectStandardOutput = $true
        $psi.RedirectStandardError = $true
        $psi.CreateNoWindow = $true

        $smokeProc = New-Object System.Diagnostics.Process
        $smokeProc.StartInfo = $psi
        $outBuilder = New-Object System.Text.StringBuilder
        $errBuilder = New-Object System.Text.StringBuilder
        $outEvent = Register-ObjectEvent -InputObject $smokeProc -EventName OutputDataReceived -Action {
            if ($null -ne $EventArgs.Data) {
                [void]$Event.MessageData.AppendLine($EventArgs.Data)
            }
        } -MessageData $outBuilder
        $errEvent = Register-ObjectEvent -InputObject $smokeProc -EventName ErrorDataReceived -Action {
            if ($null -ne $EventArgs.Data) {
                [void]$Event.MessageData.AppendLine($EventArgs.Data)
            }
        } -MessageData $errBuilder

        [void]$smokeProc.Start()
        $smokeProc.BeginOutputReadLine()
        $smokeProc.BeginErrorReadLine()

        $booted = $false
        $latestLogPath = Join-Path $smokeDir "logs\latest.log"
        $deadline = (Get-Date).AddSeconds($BootTimeoutSeconds)
        while ((Get-Date) -lt $deadline) {
            if ($smokeProc.HasExited) {
                break
            }
            if ($outBuilder.ToString() -match 'Done \(') {
                $booted = $true
                break
            }
            if (Test-Path $latestLogPath) {
                try {
                    $lfs = [System.IO.File]::Open($latestLogPath, [System.IO.FileMode]::Open, [System.IO.FileAccess]::Read, [System.IO.FileShare]::ReadWrite)
                    $sr = New-Object System.IO.StreamReader($lfs)
                    $tailText = $sr.ReadToEnd()
                    $sr.Close()
                    $lfs.Close()
                    if ($tailText -match 'Done \(') {
                        $booted = $true
                        break
                    }
                } catch {
                    Start-Sleep -Milliseconds 100
                }
            }
            Start-Sleep -Seconds 2
        }

        if (-not $booted) {
            Fail-Check "Headless server did not reach 'Done (' within ${BootTimeoutSeconds}s (exited=$($smokeProc.HasExited))"
            if (-not $smokeProc.HasExited) {
                & taskkill /PID $smokeProc.Id /T /F | Out-Null
            }
        } else {
            Pass-Check "Headless server booted cleanly to 'Done ('"
            $smokeCommands = @(
                "ess info",
                "ess modules",
                "ess reload",
                "eban SmokeTestUser 10m @spam -S",
                "checkban SmokeTestUser",
                "history SmokeTestUser",
                "allow SmokeTestUser",
                "eunban SmokeTestUser -S",
                "mute SmokeTestUser 5m test -S",
                "unmute SmokeTestUser -S",
                "lockdown smoke_check",
                "lockdown end",
                "kits list",
                "daily stats",
                "daily reload",
                "crate reload",
                "stop"
            )
            foreach ($sc in $smokeCommands) {
                $smokeProc.StandardInput.WriteLine($sc)
                $smokeProc.StandardInput.Flush()
                Start-Sleep -Milliseconds 900
            }
            $smokeProc.StandardInput.Close()
            $exited = $smokeProc.WaitForExit(90000)
            if (-not $exited) {
                Fail-Check "Headless server did not exit within 90s after stop"
                & taskkill /PID $smokeProc.Id /T /F | Out-Null
            } else {
                Start-Sleep -Milliseconds 500
                if ($smokeProc.ExitCode -ne 0) {
                    Fail-Check "Headless server exited with non-zero code $($smokeProc.ExitCode)"
                } else {
                    Pass-Check "Headless server stopped cleanly (exit code 0)"
                }
            }
        }

        Unregister-Event -SourceIdentifier $outEvent.Name -ErrorAction SilentlyContinue
        Unregister-Event -SourceIdentifier $errEvent.Name -ErrorAction SilentlyContinue
        $stdoutText = $outBuilder.ToString()
        $stderrText = $errBuilder.ToString()
        [System.IO.File]::WriteAllText($stdoutLog, $stdoutText, [System.Text.Encoding]::UTF8)
        [System.IO.File]::WriteAllText($stderrLog, $stderrText, [System.Text.Encoding]::UTF8)

        $latestLogPath = Join-Path $smokeDir "logs\latest.log"
        $logToScan = if (Test-Path $latestLogPath) { [System.IO.File]::ReadAllText($latestLogPath) } else { $stdoutText }

        $badLines = @()
        foreach ($line in ($logToScan -split "`r?`n")) {
            if ($line -match 'RareCandyEssentials|RareCandyAPI') {
                if ($line -match '/ERROR\]|SQLITE_BUSY|Uncaught|Missing item|Failed loading|Failed to apply|NullPointerException|NoSuchMethodError|ClassNotFoundException') {
                    $badLines += $line
                }
            }
        }
        if ($badLines.Count -gt 0) {
            Fail-Check "Detected $($badLines.Count) error line(s) from RareCandyEssentials/RareCandyAPI in smoke log"
            foreach ($bl in $badLines | Select-Object -First 15) {
                Write-Host "  LOG_ERR: $bl"
            }
        } else {
            Pass-Check "Zero ERROR/Exception/SQLITE_BUSY/Missing item lines from RareCandyEssentials or RareCandyAPI"
        }

        $expectedGen = @(
            "connections.toml",
            "config\core.toml",
            "config\gameplay.toml",
            "config\social.toml",
            "config\economy.toml",
            "config\moderation.toml",
            "config\discord.toml",
            "config\kits.toml",
            "config\rewards.toml",
            "config\crates.toml",
            "config\custom_commands.toml",
            "lang\messages.toml"
        )
        $cfgBase = Join-Path $smokeDir "config\rarecandyessentials"
        $missingGen = @()
        foreach ($rel in $expectedGen) {
            if (-not (Test-Path (Join-Path $cfgBase $rel))) {
                $missingGen += $rel
            }
        }
        if ($missingGen.Count -gt 0) {
            Fail-Check "Missing generated config files after boot: $($missingGen -join ', ')"
        } else {
            Pass-Check "All $($expectedGen.Count) expected config/connections/lang files generated cleanly"
        }

        $dbFile = Join-Path $smokeDir "config\rarecandyapi\rarecandy.db"
        if (Test-Path $dbFile) {
            try {
                $fs = [System.IO.File]::Open($dbFile, [System.IO.FileMode]::Open, [System.IO.FileAccess]::ReadWrite, [System.IO.FileShare]::None)
                $fs.Close()
                Pass-Check "SQLite DB file unlocked cleanly after stop ($dbFile)"
            } catch {
                Fail-Check "SQLite DB file still locked after stop: $($_.Exception.Message)"
            }
        } else {
            Write-Host "[INFO] Standalone SQLite DB path not present at $dbFile"
        }

        $smokeHighlights = ($logToScan -split "`r?`n") |
            Where-Object { $_ -match '\[RareCandyEssentials\]|MiniMessage|SQLite hardened|Unknown or incomplete|Syntax error|SmokeTestUser|Lockdown|Reloaded|Stopping the server|=== RareCandy|\[Master\]|No active|Allowlisted|Muted|Unmuted|Banned|Unbanned|Daily|Crate|Permission nodes|Flushed|Started v' } |
            Select-Object -First 100
        if ($smokeHighlights.Count -gt 0) {
            Write-Host "=== SMOKE LOG HIGHLIGHTS ==="
            foreach ($hl in $smokeHighlights) {
                Write-Host "  $hl"
            }
        }
    }
} finally {
    if ($null -ne $smokeProc -and -not $smokeProc.HasExited) {
        & taskkill /PID $smokeProc.Id /T /F | Out-Null
    }
    if (Test-Path $smokeDir) {
        Remove-Item -Recurse -Force $smokeDir -ErrorAction SilentlyContinue
    }
    $repoLogs = Join-Path $repoRoot "logs"
    if (Test-Path $repoLogs) {
        Remove-Item -Recurse -Force $repoLogs -ErrorAction SilentlyContinue
    }
    Pop-Location
}

Write-Host "=== VERIFICATION SUMMARY ==="
if ($failures.Count -gt 0) {
    Write-Host "RESULT=FAILED ($($failures.Count) issue(s))"
    exit 1
}
Write-Host "RESULT=PASSED"
exit 0
