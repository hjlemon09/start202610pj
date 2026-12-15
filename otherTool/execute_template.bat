@echo off
setlocal EnableExtensions DisableDelayedExpansion

rem ======================= EDIT HERE =======================
rem Log output directory (created automatically if missing).
set "EXECUTE_LOG_DIRECTORY=C:\hybris_logs"
rem Hybris root directory; \bin\platform is appended automatically.
rem Kept when EXECUTE_HYBRIS_ROOT is already set (build-diff-analyzer sets it to the after folder).
if not defined EXECUTE_HYBRIS_ROOT set "EXECUTE_HYBRIS_ROOT=C:\hybris"
rem Command to run after setantenv.bat; do not add CALL here.
set "EXECUTE_COMMAND=ant reinstall_addons -Dtarget.storefront=mstorefront"
rem Examples: set "EXECUTE_COMMAND=ant clean all"
rem           set "EXECUTE_COMMAND=ant initialize"
rem CMD quoting/escaping rules apply inside the SET assignment.
rem ===================== END EDIT HERE =====================

rem Run from cmd: execute_template.bat
rem Requires Windows PowerShell (powershell.exe), included with Windows.
rem Log filenames: {last folder of EXECUTE_HYBRIS_ROOT}_{bat name without extension}_yyyyMMdd_HHmmss_fff.log (UTF-8).
rem   e.g. C:\hybris -> hybris_execute_template_20261215_093000_123.log
rem Waits for a key (pause) at the end so the window stays open.
rem   Skipped when EXECUTE_NO_PAUSE is set (build-diff-analyzer sets it).

if /i "%~1"=="--execute-command" goto execute_command

set "EXECUTE_TEMPLATE_PATH=%~f0"
powershell.exe -NoLogo -NoProfile -Command "$source = [IO.File]::ReadAllText($env:EXECUTE_TEMPLATE_PATH); $marker = '# POWERSHELL_LOGGER_START'; & ([scriptblock]::Create($source.Substring($source.LastIndexOf($marker) + $marker.Length)))"
set "EXECUTE_TEMPLATE_EXIT_CODE=%ERRORLEVEL%"
if not defined EXECUTE_NO_PAUSE pause
endlocal & exit /b %EXECUTE_TEMPLATE_EXIT_CODE%

:execute_command
cd /d "%EXECUTE_HYBRIS_ROOT%\bin\platform"
if errorlevel 1 exit /b %ERRORLEVEL%

rem .\ : also found when NoDefaultCurrentDirectoryInExePath is set (current folder not searched).
call .\setantenv.bat
if errorlevel 1 exit /b %ERRORLEVEL%

setlocal DisableDelayedExpansion
@echo on
call %EXECUTE_COMMAND%
@exit /b %ERRORLEVEL%

# POWERSHELL_LOGGER_START
$ErrorActionPreference = 'Stop'
$logDirectory = $env:EXECUTE_LOG_DIRECTORY
$batchName = [IO.Path]::GetFileNameWithoutExtension($env:EXECUTE_TEMPLATE_PATH)
# Last folder name of the hybris root (trailing \ ignored); no prefix for a drive root such as C:\.
$hybrisRootName = [IO.Path]::GetFileName($env:EXECUTE_HYBRIS_ROOT.TrimEnd([char[]] '\/'))
$logFilePrefix = if ($hybrisRootName.Length -gt 0) { $hybrisRootName + '_' } else { '' }
$writer = $null
$process = $null
$commandExitCode = 1

try {
    [IO.Directory]::CreateDirectory($logDirectory) | Out-Null
    # CreateNew protects existing logs if two runs start in the same millisecond.
    for ($attempt = 0; $attempt -lt 100; $attempt++) {
        $timestamp = [DateTime]::Now.ToString('yyyyMMdd_HHmmss_fff', [Globalization.CultureInfo]::InvariantCulture)
        $logPath = [IO.Path]::Combine($logDirectory, $logFilePrefix + $batchName + '_' + $timestamp + '.log')
        try {
            $stream = [IO.File]::Open($logPath, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::Read)
            break
        } catch [IO.IOException] {
            if (-not [IO.File]::Exists($logPath) -or $attempt -eq 99) { throw }
            Start-Sleep -Milliseconds 1
        }
    }
    $writer = [IO.StreamWriter]::new($stream, [Text.UTF8Encoding]::new($false))
    $writer.AutoFlush = $true

    function Write-LogLine([string] $line) {
        $writer.WriteLine($line)
        [Console]::WriteLine($line)
    }

    Write-LogLine ('Log file: ' + $logPath)
    Write-LogLine ('Started: ' + [DateTime]::Now.ToString('yyyy-MM-dd HH:mm:ss.fff'))

    # Merge stderr inside cmd. ProcessStartInfo preserves quotes in script paths.
    $start = [Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $env:ComSpec
    $start.Arguments = '/d /s /c ""{0}" --execute-command 2>&1"' -f $env:EXECUTE_TEMPLATE_PATH
    $start.UseShellExecute = $false
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    $start.StandardOutputEncoding = [Console]::OutputEncoding
    $start.StandardErrorEncoding = [Console]::OutputEncoding
    $process = [Diagnostics.Process]::Start($start)
    $errorOutput = $process.StandardError.ReadToEndAsync()
    while ($null -ne ($line = $process.StandardOutput.ReadLine())) {
        Write-LogLine $line
    }
    $process.WaitForExit()
    $commandExitCode = $process.ExitCode
    # Normally empty; include errors from cmd itself if command parsing fails.
    if ($errorOutput.Result.Length -gt 0) {
        Write-LogLine ($errorOutput.Result.TrimEnd([char[]] "`r`n"))
    }

    Write-LogLine ('Finished: ' + [DateTime]::Now.ToString('yyyy-MM-dd HH:mm:ss.fff'))
    Write-LogLine ('Exit code: ' + $commandExitCode)
} catch {
    $commandExitCode = 1
    [Console]::Error.WriteLine('execute_template.bat: ' + $_.Exception.Message)
    if ($null -ne $writer) {
        try { $writer.WriteLine('Logging error: ' + $_.Exception.Message) } catch { }
    }
} finally {
    if ($null -ne $process) { $process.Dispose() }
    if ($null -ne $writer) { $writer.Dispose() }
}

exit $commandExitCode
