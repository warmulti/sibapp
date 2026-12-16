#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# SibVPN All-in-One Multi-Protocol VPN Node Installer (Ubuntu 22.04 / 24.04)
# Supports: OpenVPN + SSTP + L2TP + PPTP (RADIUS -> IBSx) + WireGuard + 3X-UI (VLESS/VMess/Reality)
# ==============================================================================

if [ "$(id -u)" -ne 0 ]; then
  echo "[ERROR] Run as root: sudo bash scripts/install-sibvpn-node.sh"
  exit 1
fi

export DEBIAN_FRONTEND=noninteractive

echo "============================================================"
echo "  SibVPN Multi-Protocol VPN Node Installer (Ubuntu Linux)"
echo "============================================================"

# Interactive or environment-variable configuration
SIBVPN_RADIUS_IP="${SIBVPN_RADIUS_IP:-}"
SIBVPN_RADIUS_SECRET="${SIBVPN_RADIUS_SECRET:-}"
VPN_DOMAIN="${VPN_DOMAIN:-}"
INSTALL_3XUI="${INSTALL_3XUI:-y}"

if [ -z "${SIBVPN_RADIUS_IP}" ]; then
  read -rp "SibVPN / IBSx Server IP (RADIUS 1812/1813): " SIBVPN_RADIUS_IP
fi
if [ -z "${SIBVPN_RADIUS_SECRET}" ]; then
  read -rp "SibVPN RADIUS Secret [testing123]: " SIBVPN_RADIUS_SECRET
  SIBVPN_RADIUS_SECRET="${SIBVPN_RADIUS_SECRET:-testing123}"
fi

PUBLIC_IP="$(curl -4 -s --max-time 5 https://api.ipify.org || hostname -I | awk '{print $1}')"
if [ -z "${VPN_DOMAIN}" ]; then
  read -rp "SibVPN Node Public Host/Domain [${PUBLIC_IP}]: " VPN_DOMAIN
  VPN_DOMAIN="${VPN_DOMAIN:-$PUBLIC_IP}"
fi

WAN_IFACE="$(ip -4 route show default | awk '{print $5; exit}')"
echo "[INFO] Public Host=${VPN_DOMAIN} | Public IP=${PUBLIC_IP} | WAN=${WAN_IFACE} | RADIUS=${SIBVPN_RADIUS_IP}"

# ------------------------------------------------------------------------------
# 1. System Packages, IP Forwarding & NAT
# ------------------------------------------------------------------------------
echo "[1/6] Installing prerequisites & enabling IP forwarding..."
apt-get update -y
apt-get install -y \
  curl wget openssl ca-certificates iptables iptables-persistent \
  wireguard wireguard-tools qrencode \
  openvpn easy-rsa openvpn-auth-radius \
  accel-ppp || apt-get install -y curl wget openssl ca-certificates iptables wireguard wireguard-tools openvpn easy-rsa

cat > /etc/sysctl.d/99-sibvpn.conf <<'EOF'
net.ipv4.ip_forward = 1
net.ipv6.conf.all.forwarding = 1
net.core.default_qdisc = fq
net.ipv4.tcp_congestion_control = bbr
EOF
sysctl --system >/dev/null

# NAT masquerading for all SibVPN subnets
iptables -t nat -C POSTROUTING -s 10.66.0.0/16 -o "${WAN_IFACE}" -j MASQUERADE 2>/dev/null || \
  iptables -t nat -A POSTROUTING -s 10.66.0.0/16 -o "${WAN_IFACE}" -j MASQUERADE
iptables -t nat -C POSTROUTING -s 10.100.0.0/16 -o "${WAN_IFACE}" -j MASQUERADE 2>/dev/null || \
  iptables -t nat -A POSTROUTING -s 10.100.0.0/16 -o "${WAN_IFACE}" -j MASQUERADE
netfilter-persistent save >/dev/null 2>&1 || true

# ------------------------------------------------------------------------------
# 2. WireGuard Server (UDP 51820) + Peer Provisioning Helper
# ------------------------------------------------------------------------------
echo "[2/6] Configuring SibVPN WireGuard (UDP 51820)..."
mkdir -p /etc/wireguard
chmod 700 /etc/wireguard
if [ ! -f /etc/wireguard/server_private.key ]; then
  wg genkey | tee /etc/wireguard/server_private.key | wg pubkey > /etc/wireguard/server_public.key
  chmod 600 /etc/wireguard/server_private.key
fi
WG_PRIV="$(cat /etc/wireguard/server_private.key)"
WG_PUB="$(cat /etc/wireguard/server_public.key)"

if [ ! -f /etc/wireguard/wg0.conf ]; then
  cat > /etc/wireguard/wg0.conf <<EOF
[Interface]
Address = 10.66.66.1/24
ListenPort = 51820
PrivateKey = ${WG_PRIV}
SaveConfig = true
PostUp = iptables -A FORWARD -i wg0 -j ACCEPT; iptables -t nat -A POSTROUTING -o ${WAN_IFACE} -j MASQUERADE
PostDown = iptables -D FORWARD -i wg0 -j ACCEPT; iptables -t nat -D POSTROUTING -o ${WAN_IFACE} -j MASQUERADE
EOF
  chmod 600 /etc/wireguard/wg0.conf
fi
systemctl enable --now wg-quick@wg0 || true

cat > /usr/local/bin/sibvpn-wg-add-peer <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
CLIENT_IP="${1:?Usage: sibvpn-wg-add-peer <10.66.66.X>}"
PRIV="$(wg genkey)"
PUB="$(echo "${PRIV}" | wg pubkey)"
wg set wg0 peer "${PUB}" allowed-ips "${CLIENT_IP}/32"
wg-quick save wg0 >/dev/null 2>&1 || true
echo "wg_private_key=${PRIV}"
echo "wg_address=${CLIENT_IP}/32"
echo "wg_public_key=${PUB}"
EOF
chmod +x /usr/local/bin/sibvpn-wg-add-peer

# ------------------------------------------------------------------------------
# 3. OpenVPN Server (UDP 1194) authenticated by SibVPN / IBSx RADIUS
# ------------------------------------------------------------------------------
echo "[3/6] Configuring SibVPN OpenVPN (UDP 1194) with RADIUS..."
mkdir -p /etc/openvpn/server /etc/openvpn/sibvpn-pki
if [ ! -f /etc/openvpn/sibvpn-pki/ca.crt ]; then
  openssl req -x509 -nodes -days 3650 -newkey rsa:2048 \
    -subj "/CN=SibVPN-CA" \
    -keyout /etc/openvpn/sibvpn-pki/ca.key \
    -out /etc/openvpn/sibvpn-pki/ca.crt >/dev/null 2>&1
  openssl req -nodes -newkey rsa:2048 \
    -subj "/CN=${VPN_DOMAIN}" \
    -keyout /etc/openvpn/sibvpn-pki/server.key \
    -out /etc/openvpn/sibvpn-pki/server.csr >/dev/null 2>&1
  openssl x509 -req -days 3650 -in /etc/openvpn/sibvpn-pki/server.csr \
    -CA /etc/openvpn/sibvpn-pki/ca.crt -CAkey /etc/openvpn/sibvpn-pki/ca.key -CAcreateserial \
    -out /etc/openvpn/sibvpn-pki/server.crt >/dev/null 2>&1
  openssl dhparam -out /etc/openvpn/sibvpn-pki/dh.pem 2048 >/dev/null 2>&1
fi

cat > /etc/openvpn/radiusplugin.cnf <<EOF
NAS-Identifier=sibvpn-openvpn
Service-Type=5
Framed-Protocol=1
NAS-Port-Type=5
NAS-IP-Address=${PUBLIC_IP}
OpenVPNConfig=/etc/openvpn/server/sibvpn.conf
subnet=255.255.255.0
overwriteccfiles=true
nonfatalaccounting=false
server
{
    acctport=1813
    authport=1812
    name=${SIBVPN_RADIUS_IP}
    retry=2
    wait=2
    sharedsecret=${SIBVPN_RADIUS_SECRET}
}
EOF

RADIUS_SO="$(find /usr/lib -name 'radiusplugin.so' 2>/dev/null | head -n 1 || true)"
cat > /etc/openvpn/server/sibvpn.conf <<EOF
port 1194
proto udp
dev tun
ca /etc/openvpn/sibvpn-pki/ca.crt
cert /etc/openvpn/sibvpn-pki/server.crt
key /etc/openvpn/sibvpn-pki/server.key
dh /etc/openvpn/sibvpn-pki/dh.pem
server 10.66.70.0 255.255.255.0
push "redirect-gateway def1 bypass-dhcp"
push "dhcp-option DNS 1.1.1.1"
push "dhcp-option DNS 8.8.8.8"
keepalive 10 120
cipher AES-256-GCM
persist-key
persist-tun
verify-client-cert none
username-as-common-name
$( [ -n "${RADIUS_SO}" ] && echo "plugin ${RADIUS_SO} /etc/openvpn/radiusplugin.cnf" )
verb 3
EOF

systemctl enable --now openvpn-server@sibvpn || true

cat > /etc/openvpn/sibvpn-client-template.ovpn <<EOF
client
dev tun
proto udp
remote ${VPN_DOMAIN} 1194
resolv-retry infinite
nobind
persist-key
persist-tun
remote-cert-tls server
cipher AES-256-GCM
auth-user-pass
verb 3
<ca>
$(cat /etc/openvpn/sibvpn-pki/ca.crt)
</ca>
EOF

# ------------------------------------------------------------------------------
# 4. accel-ppp (SSTP :8443/443, L2TP :1701/udp, PPTP :1723/tcp) -> RADIUS + CoA
# ------------------------------------------------------------------------------
echo "[4/6] Configuring SibVPN accel-ppp (SSTP + L2TP + PPTP) with RADIUS & CoA..."
if command -v accel-pppd >/dev/null 2>&1; then
  cat > /etc/accel-ppp.conf <<EOF
[modules]
log_file
pptp
l2tp
sstp
auth_mschap_v2
auth_chap_md5
auth_pap
radius
ippool
shaper

[core]
log-error=/var/log/accel-ppp/core.log
thread-count=4

[common]
single-session=replace

[pptp]
verbose=1
bind=0.0.0.0

[l2tp]
verbose=1
bind=0.0.0.0
port=1701

[sstp]
verbose=1
bind=0.0.0.0
port=8443
accept=ssl
ssl-pemfile=/etc/openvpn/sibvpn-pki/server.crt
ssl-keyfile=/etc/openvpn/sibvpn-pki/server.key

[ppp]
verbose=1
min-mtu=1280
mtu=1400
mru=1400
ipv4=require
ipv6=deny
lcp-echo-interval=20
lcp-echo-failure=3
mppe=prefer

[dns]
dns1=1.1.1.1
dns2=8.8.8.8

[radius]
nas-identifier=sibvpn-accel-ppp
nas-ip-address=${PUBLIC_IP}
server=${SIBVPN_RADIUS_IP},${SIBVPN_RADIUS_SECRET},auth-port=1812,acct-port=1813,req-limit=50,fail-timeout=0,max-fail=10,weight=1
dae-server=0.0.0.0:3799,${SIBVPN_RADIUS_SECRET}
acct-interim-interval=60
verbose=1

[ip-pool]
gw-ip-address=10.100.1.1
10.100.1.10-250

[log]
log-file=/var/log/accel-ppp/accel-ppp.log
level=3
EOF
  mkdir -p /var/log/accel-ppp
  systemctl enable --now accel-ppp || true
else
  echo "[WARN] accel-ppp package not found in apt repos; you can connect a MikroTik RouterOS or build accel-ppp for SSTP/L2TP/PPTP."
fi

# ------------------------------------------------------------------------------
# 5. Optional Sanaei 3X-UI (VLESS / VMess / Reality)
# ------------------------------------------------------------------------------
if [[ "${INSTALL_3XUI}" =~ ^[Yy]$ ]]; then
  echo "[5/6] Installing Sanaei 3X-UI (VLESS / VMess / Reality)..."
  if ! command -v x-ui >/dev/null 2>&1; then
    bash <(curl -Ls https://raw.githubusercontent.com/mhsanaei/3x-ui/master/install.sh) <<< $'n\n' || \
      echo "[WARN] 3X-UI auto-install skipped; run manually: bash <(curl -Ls https://raw.githubusercontent.com/mhsanaei/3x-ui/master/install.sh)"
  else
    echo "[INFO] 3X-UI is already installed."
  fi
fi

# ------------------------------------------------------------------------------
# 6. Firewall Rules (UFW)
# ------------------------------------------------------------------------------
echo "[6/6] Opening SibVPN ports in UFW (if active)..."
if command -v ufw >/dev/null 2>&1 && ufw status | grep -q "Status: active"; then
  ufw allow 443/tcp comment 'SibVPN VLESS/Reality or SSTP' || true
  ufw allow 8443/tcp comment 'SibVPN SSTP' || true
  ufw allow 1194/udp comment 'SibVPN OpenVPN' || true
  ufw allow 1701/udp comment 'SibVPN L2TP' || true
  ufw allow 1723/tcp comment 'SibVPN PPTP' || true
  ufw allow 51820/udp comment 'SibVPN WireGuard' || true
  ufw allow 3799/udp comment 'SibVPN RADIUS CoA/PoD' || true
fi

echo ""
echo "============================================================"
echo "  SibVPN Multi-Protocol VPN Node Ready!"
echo "============================================================"
echo "  Public Host        : ${VPN_DOMAIN}"
echo "  WireGuard Endpoint : ${VPN_DOMAIN}:51820"
echo "  WireGuard PubKey   : ${WG_PUB}"
echo "  OpenVPN Client File: /etc/openvpn/sibvpn-client-template.ovpn"
echo "  SSTP Port          : 8443 (TLS)"
echo "  L2TP Port          : 1701 (UDP)"
echo "  PPTP Port          : 1723 (TCP)"
echo "  Add WG Peer Helper : sibvpn-wg-add-peer 10.66.66.2"
echo ""
echo "  Register this node in Admin Panel -> RAS Devices:"
echo "    Vendor        : accel_ppp"
echo "    IP Address    : ${PUBLIC_IP}"
echo "    RADIUS Secret : ${SIBVPN_RADIUS_SECRET}"
echo "    CoA Port      : 3799"
echo "    Custom Attributes:"
echo "      vpn_host         = ${VPN_DOMAIN}"
echo "      vpn_protocols    = sstp,l2tp,pptp,openvpn,wireguard"
echo "      sstp_port        = 8443"
echo "      sstp_tls_insecure= true"
echo "      l2tp_port        = 1701"
echo "      pptp_port        = 1723"
echo "      openvpn_port     = 1194"
echo "      wg_port          = 51820"
echo "      wg_server_pubkey = ${WG_PUB}"
echo "============================================================"
