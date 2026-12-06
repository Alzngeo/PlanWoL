# WOL 远程中继（wol-relay）

手机不在局域网时，用这台常开设备把魔术包转发进局域网。

## 为什么需要它

魔术包是二层广播：电脑睡眠时网卡只在本网段监听，公网/NAT 后面收不到。所以手机先把包发给**局域网内的中继**（UDP，可带令牌），中继校验后在本地广播。

## 使用

需要 Node.js 18+。

```bash
node wol-relay.mjs --token=改成长随机串 --port=9 --verbose
```

| 参数 | 说明 |
|---|---|
| `--token=` | 必填（或用 `--allow-any` 显式放开），手机端要填同一个 |
| `--port=` | 监听端口，默认 9 |
| `--wake-port=` | 本地广播端口，默认 9 |
| `--broadcast=` | 额外广播地址，逗号分隔，如 `192.168.5.255` |
| `--allow-any` | 不校验令牌（仅可信网络） |
| `--verbose` | 打印每次唤醒 |

启动后会监听 IPv4 与 IPv6，嗅探到的广播目标包括 `255.255.255.255` 和每个网卡的定向广播（如 `192.168.5.255`）。

## 让手机能从外网连进来

三选一：

1. **IPv4 端口映射**：路由器把 UDP 9 转发到中继设备的内网 IP:9。
2. **IPv6 直连**：中继设备有公网 IPv6，防火墙放行该 UDP 端口，手机地址填 IPv6（如 `2408:...`）。
3. **组网工具**（推荐，免端口映射）：中继设备和手机都加入 Tailscale / ZeroTier / WireGuard，手机填中继的组网 IP。

## 开机自启

Linux（systemd）：

```ini
[Unit]
Description=WOL relay
After=network-online.target

[Service]
ExecStart=/usr/bin/node /opt/wol-relay/wol-relay.mjs --token=YOUR_TOKEN
Restart=always

[Install]
WantedBy=multi-user.target
```

Windows（计划任务）：

```powershell
schtasks /Create /TN "WOL relay" /SC ONSTART /RU SYSTEM ^
  /TR "node C:\path\wol-relay.mjs --token=YOUR_TOKEN"
```

## 安全

- 令牌是明文放在 UDP 包里，只防误触和低成本的滥用；不要在公网裸奔 `--allow-any`。
- 建议只对 VPN 网段或固定来源 IP 开放端口。
- 令牌泄露就换一个，手机端同步修改。

## 自测

```bash
node relay-test.mjs
```

覆盖：魔术包解析、令牌匹配/拒绝、定向广播计算、参数解析。
