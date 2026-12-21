#Requires -Version 5.1
<#
.SYNOPSIS
    Installs Umbrix Workstation on Windows (current user, no admin required).

.DESCRIPTION
    Downloads the latest Umbrix Windows x64 portable release from GitHub,
    unblocks the archive, extracts it to %LOCALAPPDATA%\Programs\Umbrix,
    creates a Start Menu shortcut, and adds Umbrix to the user's PATH.

.EXAMPLE
    irm https://raw.githubusercontent.com/walensaz/Umbrix/master/install.ps1 | iex

.NOTES
    Optional environment variables:
      UMBRIX_VERSION      Pin a specific release tag/version (e.g. v1.2.0 or 1.2.0)
      UMBRIX_INSTALL_DIR  Override install directory (default: %LOCALAPPDATA%\Programs\Umbrix)
      UMBRIX_NO_PATH      Set to 1 to skip adding Umbrix to the user PATH
#>

$ErrorActionPreference = 'Stop'

# Ensure TLS 1.2 is enabled on Windows PowerShell 5.1
try {
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
} catch {
    # Ignore on newer PowerShell/.NET runtimes where TLS is OS-managed
}

$Repo = "walensaz/Umbrix"
$InstallDir = if ($env:UMBRIX_INSTALL_DIR) { $env:UMBRIX_INSTALL_DIR } else { Join-Path $env:LOCALAPPDATA "Programs\Umbrix" }

function Write-Step([string]$Message) {
    Write-Host "==> " -ForegroundColor Cyan -NoNewline
    Write-Host $Message -ForegroundColor White
}

function Resolve-LatestTag([string]$Repository) {
    # Follow redirect without hitting GitHub REST API rate limits
    try {
        $request = [System.Net.HttpWebRequest]::Create("https://github.com/$Repository/releases/latest")
        $request.AllowAutoRedirect = $false
        $request.UserAgent = "Umbrix-Installer"
        $response = $request.GetResponse()
        try {
            $location = $response.Headers["Location"]
            if ($location -and $location -match '/releases/tag/(v[^/?#]+)$') {
                return $Matches[1]
            }
        } finally {
            $response.Close()
        }
    } catch {
        # Fall through to API fallback
    }

    $release = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repository/releases/latest" -Headers @{ "User-Agent" = "Umbrix-Installer" }
    if ($release.tag_name) {
        return $release.tag_name
    }

    throw "Could not determine the latest release from github.com/$Repository. Set `$env:UMBRIX_VERSION = 'v1.2.0' and retry."
}

# 1. Check if Umbrix is currently running
$running = Get-Process -Name "Umbrix" -ErrorAction SilentlyContinue
if ($running) {
    throw "Umbrix is currently running. Please close Umbrix and re-run this installer."
}

# 2. Resolve release tag and version
if ($env:UMBRIX_VERSION) {
    $Tag = $env:UMBRIX_VERSION.Trim()
    if (-not $Tag.StartsWith("v")) {
        $Tag = "v$Tag"
    }
} else {
    Write-Step "Checking latest Umbrix release..."
    $Tag = Resolve-LatestTag -Repository $Repo
}

$Version = $Tag.TrimStart("v")
$AssetName = "Umbrix-$Version-windows-x64-portable.zip"
$DownloadUrl = "https://github.com/$Repo/releases/download/$Tag/$AssetName"

# 3. Prepare temporary workspace
$TempDir = Join-Path ([System.IO.Path]::GetTempPath()) ("umbrix-install-" + [System.Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $TempDir -Force | Out-Null

try {
    $ZipPath = Join-Path $TempDir $AssetName
    $ExtractDir = Join-Path $TempDir "extract"

    Write-Step "Downloading Umbrix $Tag ($AssetName)..."
    $previousProgress = $ProgressPreference
    $ProgressPreference = 'SilentlyContinue'
    try {
        Invoke-WebRequest -Uri $DownloadUrl -OutFile $ZipPath -UseBasicParsing
    } finally {
        $ProgressPreference = $previousProgress
    }

    # Clear Mark-of-the-Web so extracted files aren't flagged by SmartScreen/Zone.Identifier
    Unblock-File -Path $ZipPath -ErrorAction SilentlyContinue

    Write-Step "Extracting archive..."
    Expand-Archive -Path $ZipPath -DestinationPath $ExtractDir -Force

    # Portable ZIP wraps files in an Umbrix\ folder
    $SourceDir = Join-Path $ExtractDir "Umbrix"
    if (-not (Test-Path (Join-Path $SourceDir "Umbrix.exe"))) {
        if (Test-Path (Join-Path $ExtractDir "Umbrix.exe")) {
            $SourceDir = $ExtractDir
        } else {
            throw "Expected Umbrix.exe inside $AssetName, but it was not found."
        }
    }

    # 4. Install to %LOCALAPPDATA%\Programs\Umbrix
    $ParentDir = Split-Path -Path $InstallDir -Parent
    if (-not (Test-Path $ParentDir)) {
        New-Item -ItemType Directory -Path $ParentDir -Force | Out-Null
    }

    if (Test-Path $InstallDir) {
        Write-Step "Replacing existing installation at $InstallDir..."
        Remove-Item -Path $InstallDir -Recurse -Force
    }

    Write-Step "Installing Umbrix to $InstallDir..."
    Move-Item -Path $SourceDir -Destination $InstallDir

    $ExePath = Join-Path $InstallDir "Umbrix.exe"
    Unblock-File -Path $ExePath -ErrorAction SilentlyContinue

    # 5. Create Start Menu shortcut
    Write-Step "Creating Start Menu shortcut..."
    $StartMenuPrograms = Join-Path $env:APPDATA "Microsoft\Windows\Start Menu\Programs"
    if (Test-Path $StartMenuPrograms) {
        $ShortcutPath = Join-Path $StartMenuPrograms "Umbrix.lnk"
        $WshShell = New-Object -ComObject WScript.Shell
        $Shortcut = $WshShell.CreateShortcut($ShortcutPath)
        $Shortcut.TargetPath = $ExePath
        $Shortcut.WorkingDirectory = $InstallDir
        $Shortcut.IconLocation = "$ExePath,0"
        $Shortcut.Description = "Umbrix Workstation - High-performance log & forensic analysis"
        $Shortcut.Save()
    }

    # 6. Add install directory to user PATH (no admin required)
    $PathAdded = $false
    if ($env:UMBRIX_NO_PATH -ne "1") {
        $UserPath = [Environment]::GetEnvironmentVariable("Path", "User")
        $NormalizedTarget = $InstallDir.TrimEnd('\')
        $PathEntries = @()
        if ($UserPath) {
            $PathEntries = $UserPath -split ';' | Where-Object { $_ -and $_.Trim() -ne '' }
        }
        $AlreadyInPath = $false
        foreach ($entry in $PathEntries) {
            if ($entry.TrimEnd('\') -ieq $NormalizedTarget) {
                $AlreadyInPath = $true
                break
            }
        }
        if (-not $AlreadyInPath) {
            Write-Step "Adding $InstallDir to your user PATH..."
            $NewUserPath = ($PathEntries + $InstallDir) -join ';'
            [Environment]::SetEnvironmentVariable("Path", $NewUserPath, "User")
            $env:Path = "$env:Path;$InstallDir"
            $PathAdded = $true
        }
    }

    Write-Host ""
    Write-Host "Umbrix $Tag installed successfully!" -ForegroundColor Green
    Write-Host ""
    Write-Host "  Install Dir:  $InstallDir"
    Write-Host "  Executable:   $ExePath"
    Write-Host ""
    Write-Host "Launch Umbrix:" -ForegroundColor White
    Write-Host "  - Start Menu:     Search for 'Umbrix'"
    Write-Host "  - Terminal:       Umbrix C:\path\to\logfile.log"
    if ($PathAdded) {
        Write-Host "                    (Open a new terminal window if 'Umbrix' is not recognized yet)" -ForegroundColor DarkGray
    }
    $ContextMenuScript = Join-Path $InstallDir "register-open-with.bat"
    if (Test-Path $ContextMenuScript) {
        Write-Host ""
        Write-Host "Optional: Add 'Open with Umbrix' to Windows Explorer right-click menu:" -ForegroundColor White
        Write-Host "  & `"$ContextMenuScript`"" -ForegroundColor DarkGray
    }
    Write-Host ""
} finally {
    if (Test-Path $TempDir) {
        Remove-Item -Path $TempDir -Recurse -Force -ErrorAction SilentlyContinue
    }
}
