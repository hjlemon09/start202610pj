@echo off
setlocal EnableExtensions DisableDelayedExpansion
rem Run from cmd: execute_template.bat
rem Requires Windows PowerShell (powershell.exe), included with Windows.
rem Edit only the CALL command in the EDIT HERE section below.
rem Logs: C:\hybris_logs\yyyyMMdd_HHmmss-fff.log (UTF-8).

if /i "%~1"=="--execute-command" goto execute_command

set "EXECUTE_TEMPLATE_PATH=%~f0"
powershell.exe -NoLogo -NoProfile -Command "$source = [IO.File]::ReadAllText($env:EXECUTE_TEMPLATE_PATH); $marker = '# POWERSHELL_LOGGER_START'; & ([scriptblock]::Create($source.Substring($source.LastIndexOf($marker) + $marker.Length)))"
set "EXECUTE_TEMPLATE_EXIT_CODE=%ERRORLEVEL%"
endlocal & exit /b %EXECUTE_TEMPLATE_EXIT_CODE%

:execute_command
cd /d "C:\hybris\bin\platform"
if errorlevel 1 exit /b %ERRORLEVEL%

call setantenv.bat
if errorlevel 1 exit /b %ERRORLEVEL%

rem ======================= EDIT HERE =======================
rem Replace the following CALL line with your desired command.
rem Examples: call ant clean all
rem           call ant initialize
@echo on
call ant reinstall addons -Dtarget.storefront=mstorefront
@exit /b %ERRORLEVEL%

# POWERSHELL_LOGGER_START
$ErrorActionPreference = 'Stop'
$logDirectory = 'C:\hybris_logs'
$writer = $null
$process = $null
$commandExitCode = 1

try {
    [IO.Directory]::CreateDirectory($logDirectory) | Out-Null
    # CreateNew protects existing logs if two runs start in the same millisecond.
    for ($attempt = 0; $attempt -lt 100; $attempt++) {
        $timestamp = [DateTime]::Now.ToString('yyyyMMdd_HHmmss-fff', [Globalization.CultureInfo]::InvariantCulture)
        $logPath = [IO.Path]::Combine($logDirectory, $timestamp + '.log')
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
