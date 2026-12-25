#!/usr/bin/env bash
# Builds the signed APT repository for the desktop app (a "flat" repository: everything in one
# folder, which GitHub Pages serves). Used by .github/workflows/desktop-release.yml; runs locally too.
#
#   desktop/packaging/apt-repo.sh <folder with the .deb files> <output folder> <GPG key id>
#
# Needs dpkg-dev (dpkg-scanpackages), apt-utils (apt-ftparchive) and gpg with the secret key.
# Output: the .debs, Packages(.gz), Release, InRelease, Release.gpg, the public key worktime.gpg
# (binary, for /usr/share/keyrings) and install.sh (what users run once).
set -euo pipefail

debs="$1"
out="$2"
key="$3"
url="${REPO_URL:-https://example.invalid/worktime}"

mkdir -p "$out"
cp "$debs"/*.deb "$out"/
cd "$out"
dpkg-scanpackages --multiversion . /dev/null > Packages
gzip -9kf Packages
apt-ftparchive \
    -o APT::FTPArchive::Release::Origin=WorkTime \
    -o APT::FTPArchive::Release::Label=WorkTime \
    -o APT::FTPArchive::Release::Description="WorkTime desktop app" \
    release . > Release
rm -f InRelease Release.gpg
# A key with a passphrase: give it in APT_GPG_PASSPHRASE.
sign=(gpg --batch --yes --local-user "$key")
if [ -n "${APT_GPG_PASSPHRASE:-}" ]; then sign+=(--pinentry-mode loopback --passphrase "$APT_GPG_PASSPHRASE"); fi
"${sign[@]}" --clearsign -o InRelease Release
"${sign[@]}" --armor --detach-sign -o Release.gpg Release
gpg --batch --yes --export "$key" > worktime.gpg

cat > install.sh <<SH
#!/bin/sh
# Adds the WorkTime APT repository and installs WorkTime. Updates then come with the normal system updates.
set -e
curl -fsSL $url/worktime.gpg | sudo tee /usr/share/keyrings/worktime.gpg > /dev/null
echo "deb [signed-by=/usr/share/keyrings/worktime.gpg] $url ./" | sudo tee /etc/apt/sources.list.d/worktime.list > /dev/null
sudo apt-get update
sudo apt-get install -y worktime libsecret-tools
SH
chmod +x install.sh
echo "APT repository ready in $out"
