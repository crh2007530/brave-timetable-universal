#!/usr/bin/env bash
set -euo pipefail

# 在 Linux 服务器上以 root 运行：
#   ADMIN_TOKEN="换成你的强密码" bash deploy.sh
# 前置：已安装 Python 3.11+（python3 --version）

TARGET_DIR="/opt/campus-guide"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
SERVER_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"

if [[ -z "${ADMIN_TOKEN:-}" ]]; then
  echo "请先传入强管理口令，例如："
  echo '  ADMIN_TOKEN="MyStrongPass_2026" bash deploy.sh'
  exit 1
fi

mkdir -p "${TARGET_DIR}/media"
cp "${SERVER_DIR}/campus_guide.py" "${TARGET_DIR}/campus_guide.py"
cp "${SERVER_DIR}/admin_panel.html" "${TARGET_DIR}/admin_panel.html"

if [[ ! -f "${TARGET_DIR}/campus-shops.json" ]]; then
  cp "${SCRIPT_DIR}/campus-shops.sample.json" "${TARGET_DIR}/campus-shops.json"
  echo "已初始化示例店铺目录：${TARGET_DIR}/campus-shops.json"
fi

cat > "${TARGET_DIR}/campus-guide.env" <<EOF
ADMIN_TOKEN=${ADMIN_TOKEN}
EOF
chmod 600 "${TARGET_DIR}/campus-guide.env"

cp "${SCRIPT_DIR}/campus-guide.service" /etc/systemd/system/campus-guide.service
systemctl daemon-reload
systemctl enable --now campus-guide.service
systemctl status campus-guide.service --no-pager

echo ""
echo "服务已监听本机 127.0.0.1:8091！"
echo "下一步：配置 nginx-campus-guide.conf（HTTPS 反代），然后手机浏览器访问 https://你的域名/admin 即可拍照录店。"
