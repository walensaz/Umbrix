#!/usr/bin/env bash
set -euo pipefail

# Umbrix macOS Installer
# Installs Umbrix.app to /Applications (or ~/Applications if not writable),
# clears Gatekeeper quarantine, and installs an optional `umbrix` CLI wrapper.
#
# Usage:
#   curl -fsSL https://raw.githubusercontent.com/walensaz/Umbrix/master/install.sh | bash
#
# Optional environment variables:
#   UMBRIX_VERSION      Pin a specific release tag/version (e.g. v1.2.0 or 1.2.0)
#   UMBRIX_INSTALL_DIR  Override install directory (default: /Applications, fallback: ~/Applications)
#   UMBRIX_NO_CLI       Set to 1 to skip installing the `umbrix` CLI wrapper

REPO="walensaz/Umbrix"
APP_NAME="Umbrix.app"

# Colors (disabled when not attached to a TTY or when NO_COLOR is set)
if [ -t 1 ] && [ -z "${NO_COLOR:-}" ]; then
  BOLD="\033[1m"
  TEAL="\033[38;5;43m"
  YELLOW="\033[33m"
  RED="\033[31m"
  DIM="\033[2m"
  RESET="\033[0m"
else
  BOLD=""
  TEAL=""
  YELLOW=""
  RED=""
  DIM=""
  RESET=""
fi

info()  { printf "%b==>%b %s\n" "${TEAL}${BOLD}" "${RESET}" "$*"; }
warn()  { printf "%b[warn]%b %s\n" "${YELLOW}${BOLD}" "${RESET}" "$*" >&2; }
error() { printf "%b[error]%b %s\n" "${RED}${BOLD}" "${RESET}" "$*" >&2; exit 1; }

# 1. Verify platform
OS="$(uname -s)"
if [ "$OS" != "Darwin" ]; then
  error "This installer is for macOS. On Windows, run install.ps1; on Linux, build from source with ./gradlew :umbrix-app:run"
fi

ARCH="$(uname -m)"
if [ "$ARCH" != "arm64" ]; then
  warn "Detected architecture '${ARCH}'. Pre-built macOS releases target Apple Silicon (arm64)."
  warn "If the app fails to launch on Intel Macs, build from source: ./gradlew :umbrix-app:packagePortableZip"
fi

# 2. Check if Umbrix is currently running
if pgrep -x "Umbrix" >/dev/null 2>&1; then
  error "Umbrix is currently running. Please quit Umbrix and re-run this installer."
fi

# 3. Resolve release tag and version (avoids GitHub API rate limits via redirect)
resolve_latest_tag() {
  local effective_url tag
  effective_url="$(curl -fsSLI -o /dev/null -w '%{url_effective}' "https://github.com/${REPO}/releases/latest" 2>/dev/null || true)"
  tag="${effective_url##*/}"
  if [[ "$tag" == v* ]]; then
    printf "%s" "$tag"
    return 0
  fi

  # Fallback to GitHub API if redirect lookup failed
  tag="$(curl -fsSL "https://api.github.com/repos/${REPO}/releases/latest" \
    | sed -n 's/.*"tag_name"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' \
    | head -n 1)"
  if [ -n "$tag" ]; then
    printf "%s" "$tag"
    return 0
  fi

  return 1
}

if [ -n "${UMBRIX_VERSION:-}" ]; then
  TAG="${UMBRIX_VERSION}"
  [[ "$TAG" == v* ]] || TAG="v${TAG}"
else
  info "Checking latest Umbrix release..."
  TAG="$(resolve_latest_tag)" || error "Could not determine the latest release from github.com/${REPO}. Set UMBRIX_VERSION=v1.2.0 and retry."
fi

VERSION="${TAG#v}"
ASSET_NAME="Umbrix-${VERSION}-macos-portable.zip"
DOWNLOAD_URL="https://github.com/${REPO}/releases/download/${TAG}/${ASSET_NAME}"

# 4. Prepare temporary workspace with guaranteed cleanup
TMP_DIR="$(mktemp -d -t umbrix-install.XXXXXX)"
cleanup() {
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

ZIP_PATH="${TMP_DIR}/${ASSET_NAME}"
EXTRACT_DIR="${TMP_DIR}/extract"
mkdir -p "$EXTRACT_DIR"

info "Downloading Umbrix ${TAG} (${ASSET_NAME})..."
if ! curl -fL --progress-bar "$DOWNLOAD_URL" -o "$ZIP_PATH"; then
  error "Failed to download ${DOWNLOAD_URL}. Check https://github.com/${REPO}/releases for available assets."
fi

# 5. Extract preserving macOS bundle permissions and metadata
info "Extracting ${APP_NAME}..."
ditto -xk "$ZIP_PATH" "$EXTRACT_DIR"

EXTRACTED_APP="${EXTRACT_DIR}/${APP_NAME}"
if [ ! -d "$EXTRACTED_APP" ]; then
  error "Expected ${APP_NAME} inside ${ASSET_NAME}, but it was not found."
fi

# 6. Resolve install directory and install Umbrix.app
# Default: /Applications if writable by the current user, otherwise ~/Applications.
# If UMBRIX_INSTALL_DIR is explicitly set, honor it (using sudo only if needed).
USE_SUDO=""
if [ -n "${UMBRIX_INSTALL_DIR:-}" ]; then
  INSTALL_DIR="${UMBRIX_INSTALL_DIR}"
  TARGET_APP="${INSTALL_DIR}/${APP_NAME}"
  if [ ! -d "$INSTALL_DIR" ]; then
    if ! mkdir -p "$INSTALL_DIR" 2>/dev/null; then
      USE_SUDO="sudo"
      sudo mkdir -p "$INSTALL_DIR"
    fi
  elif [ ! -w "$INSTALL_DIR" ] || { [ -e "$TARGET_APP" ] && [ ! -w "$TARGET_APP" ]; }; then
    USE_SUDO="sudo"
  fi
else
  SYSTEM_APPS_DIR="/Applications"
  USER_APPS_DIR="${HOME}/Applications"
  if [ -d "$SYSTEM_APPS_DIR" ] && [ -w "$SYSTEM_APPS_DIR" ] && { [ ! -e "${SYSTEM_APPS_DIR}/${APP_NAME}" ] || [ -w "${SYSTEM_APPS_DIR}/${APP_NAME}" ]; }; then
    INSTALL_DIR="$SYSTEM_APPS_DIR"
  else
    INSTALL_DIR="$USER_APPS_DIR"
    warn "No write permission for ${SYSTEM_APPS_DIR}; installing to ${INSTALL_DIR} instead."
    mkdir -p "$INSTALL_DIR"
  fi
  TARGET_APP="${INSTALL_DIR}/${APP_NAME}"
fi

if [ -d "$TARGET_APP" ]; then
  info "Replacing existing installation at ${TARGET_APP}..."
  ${USE_SUDO} rm -rf "$TARGET_APP"
fi

info "Installing ${APP_NAME} to ${INSTALL_DIR}..."
${USE_SUDO} mv "$EXTRACTED_APP" "$TARGET_APP"

# 7. Clear macOS Gatekeeper quarantine attribute for unsigned early-release builds
info "Clearing macOS quarantine attributes..."
${USE_SUDO} xattr -cr "$TARGET_APP" 2>/dev/null || true

# 8. Install `umbrix` CLI wrapper (uses exec wrapper instead of symlink for jpackage path safety)
CLI_INSTALLED_PATH=""
if [ "${UMBRIX_NO_CLI:-0}" != "1" ]; then
  CLI_WRAPPER_CONTENT="#!/bin/sh
exec \"${TARGET_APP}/Contents/MacOS/Umbrix\" \"\$@\"
"
  if [ -d "/usr/local/bin" ] && [ -w "/usr/local/bin" ]; then
    printf "%s" "$CLI_WRAPPER_CONTENT" > "/usr/local/bin/umbrix"
    chmod +x "/usr/local/bin/umbrix"
    CLI_INSTALLED_PATH="/usr/local/bin/umbrix"
  elif [ -d "/opt/homebrew/bin" ] && [ -w "/opt/homebrew/bin" ]; then
    printf "%s" "$CLI_WRAPPER_CONTENT" > "/opt/homebrew/bin/umbrix"
    chmod +x "/opt/homebrew/bin/umbrix"
    CLI_INSTALLED_PATH="/opt/homebrew/bin/umbrix"
  else
    LOCAL_BIN="${HOME}/.local/bin"
    mkdir -p "$LOCAL_BIN"
    printf "%s" "$CLI_WRAPPER_CONTENT" > "${LOCAL_BIN}/umbrix"
    chmod +x "${LOCAL_BIN}/umbrix"
    CLI_INSTALLED_PATH="${LOCAL_BIN}/umbrix"
  fi
fi

printf "\n%bUmbrix %s installed successfully!%b\n\n" "${TEAL}${BOLD}" "${TAG}" "${RESET}"
printf "  %bApp:%b    %s\n" "${BOLD}" "${RESET}" "${TARGET_APP}"
if [ -n "$CLI_INSTALLED_PATH" ]; then
  printf "  %bCLI:%b    %s\n" "${BOLD}" "${RESET}" "${CLI_INSTALLED_PATH}"
fi
printf "\n%bLaunch Umbrix:%b\n" "${BOLD}" "${RESET}"
printf "  • Spotlight / Applications: open %s\n" "${TARGET_APP}"
printf "  • Terminal:                 open -a Umbrix\n"
if [ -n "$CLI_INSTALLED_PATH" ]; then
  if [[ ":${PATH}:" == *":$(dirname "$CLI_INSTALLED_PATH"):"* ]]; then
    printf "  • Open a log file:          umbrix /path/to/logfile.log\n"
  else
    printf "  • Open a log file:          %s /path/to/logfile.log\n" "${CLI_INSTALLED_PATH}"
    printf "    %b(Tip: add %s to your PATH in ~/.zshrc)%b\n" "${DIM}" "$(dirname "$CLI_INSTALLED_PATH")" "${RESET}"
  fi
fi
printf "\n"
