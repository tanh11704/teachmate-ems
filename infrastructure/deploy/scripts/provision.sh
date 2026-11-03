#!/usr/bin/env bash
# One-time setup of a fresh Ubuntu 22.04/24.04 VPS. Run as root:
#   DEPLOY_PUBLIC_KEY="ssh-ed25519 AAAA... teachmate-cd" bash provision.sh
set -euo pipefail

[[ $EUID -eq 0 ]] || { echo "Run as root." >&2; exit 1; }
: "${DEPLOY_PUBLIC_KEY:?Set DEPLOY_PUBLIC_KEY to the CD public key}"

APP_DIR=/opt/teachmate
DEPLOY_USER=deploy
SWAP_SIZE=${SWAP_SIZE:-2G}
export DEBIAN_FRONTEND=noninteractive

echo "==> Base packages and timezone"
timedatectl set-timezone Asia/Ho_Chi_Minh
apt-get update
apt-get -y upgrade
apt-get install -y ca-certificates curl gnupg openssl ufw fail2ban unattended-upgrades

echo "==> Docker Engine (official repository)"
if ! command -v docker >/dev/null 2>&1; then
  install -m 0755 -d /etc/apt/keyrings
  curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
  chmod a+r /etc/apt/keyrings/docker.asc
  # shellcheck disable=SC1091
  . /etc/os-release
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu ${UBUNTU_CODENAME:-$VERSION_CODENAME} stable" \
    >/etc/apt/sources.list.d/docker.list
  apt-get update
  apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
fi
cat >/etc/docker/daemon.json <<'JSON'
{
  "log-driver": "json-file",
  "log-opts": { "max-size": "10m", "max-file": "3" }
}
JSON
systemctl enable docker
systemctl restart docker

echo "==> Swap ($SWAP_SIZE)"
if ! swapon --show | grep -q '^/swapfile'; then
  fallocate -l "$SWAP_SIZE" /swapfile
  chmod 600 /swapfile
  mkswap /swapfile
  swapon /swapfile
  grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' >>/etc/fstab
fi
echo 'vm.swappiness=10' >/etc/sysctl.d/99-teachmate.conf
sysctl --system >/dev/null

echo "==> Deploy user"
id "$DEPLOY_USER" >/dev/null 2>&1 || useradd --create-home --shell /bin/bash "$DEPLOY_USER"
usermod -aG docker "$DEPLOY_USER"
install -d -m 700 -o "$DEPLOY_USER" -g "$DEPLOY_USER" "/home/$DEPLOY_USER/.ssh"
keys="/home/$DEPLOY_USER/.ssh/authorized_keys"
touch "$keys"
grep -qxF "$DEPLOY_PUBLIC_KEY" "$keys" || echo "$DEPLOY_PUBLIC_KEY" >>"$keys"
chown "$DEPLOY_USER:$DEPLOY_USER" "$keys"
chmod 600 "$keys"

echo "==> Application directory"
install -d -m 750 -o "$DEPLOY_USER" -g "$DEPLOY_USER" "$APP_DIR" "$APP_DIR/backups" "$APP_DIR/scripts"

echo "==> Firewall (SSH, HTTP, HTTPS)"
ufw allow OpenSSH
ufw allow 80/tcp
ufw allow 443/tcp
ufw allow 443/udp
ufw --force enable

echo "==> Nightly backup at 02:30"
cat >/etc/cron.d/teachmate-backup <<CRON
30 2 * * * $DEPLOY_USER $APP_DIR/scripts/backup.sh nightly >>$APP_DIR/backups/backup.log 2>&1
CRON

systemctl enable --now fail2ban unattended-upgrades

cat <<DONE

Provisioning finished.
Next: copy the deploy bundle to $APP_DIR, then as $DEPLOY_USER run scripts/init-env.sh.
Once you can log in with your own SSH key, consider setting
"PasswordAuthentication no" in /etc/ssh/sshd_config and restarting ssh.
DONE
