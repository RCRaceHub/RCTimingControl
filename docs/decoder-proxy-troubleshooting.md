# Debug guide: a timing program can't connect to the decoder proxy on another laptop

This is for the setup where one laptop runs the **recorder/proxy** (the only program connected to the decoder) and a timing program on a **different laptop** connects to it: RCTimingControl, or the club's other system (RC Timing, RCResults). The setups are in [run-alongside.md](run-alongside.md) and [race-day-docker.md](race-day-docker.md). The symptom is that the IP addresses look right but the DECODER badge never turns green, or **Test Connection** fails.

```
decoder 192.168.1.50:5100  <--  [proxy laptop 192.168.1.20 : 5100]  <--  [timing laptop: RCTC]
```

Work from the decoder outwards. Each step checks one hop, and the first one that fails is your problem. Stop at the first failure and fix it before going on.

## A third-party program (RC Timing, RCResults) that only has an IP box

Such a program has no port setting, so it will use the decoder's own port, **5100**. The proxy shares on 5100 by default (`PROXY_PORT` and `--listen-port` change that, so make sure you didn't). Put the **proxy laptop's address** in its IP box, not the decoder's. The proxy sends each record exactly as the decoder sent it, so checksums are unchanged, and it never answers or passes on anything the client sends (it does log it, see below). What it cannot do is answer a program that **sends commands to the decoder or waits for a reply**: nothing ever answers. The decoder's RC-4 text stream needs no handshake, so most programs only read; this has not been confirmed for RC Timing.

Tell the network from the program with the proxy log, with the connection attempt running:

| Proxy log when the program tries | Means |
|---|---|
| Nothing at all | The connection never arrived: wrong IP, a firewall, or another network (steps 3 to 6). Test from that laptop with `Test-NetConnection <proxy IP> -Port 5100`. |
| `Client connected: 192.168.x.x` then `Client ... closed its sending side` or `Client ... gone` straight away | It reached the proxy but gave up at once. The program expects something from the decoder that the proxy doesn't do. Keep the log and send it to us. |
| `Client ... sent N bytes: "..." (hex ...)` | The program sends something to the decoder, which the proxy does not answer. Keep these lines and send them to us. |
| `Client connected` and it stays | The proxy side is fine. The records are flowing; look at the program's own settings (is it set to the right decoder type and the right port). |

The proxy log shows what such a program sends after it connects (up to the first 4 KiB of each connection), so there is nothing else to run. Save the log before you remove the containers, which deletes it: `docker compose -f docker-compose.raceday.yml logs recorder > proxy.log`. Nothing is logged if the program only listens. A change to the proxy needs the image rebuilt: `docker compose -f docker-compose.raceday.yml up -d --build`.

## What RCTC's message tells you (when RCTC is the program connecting)

| What RCTC says | What it means |
|---|---|
| "Could not find a host called ..." | The host text is wrong or has a typo. |
| "Could not connect to host:port" | The timing laptop can't open a TCP connection to the proxy. Go to steps 3 to 6. |
| "Connected, but no valid decoder records arrived" | The TCP connection works but nothing comes through. The proxy has lost the decoder, or it is not a proxy. Go to steps 1 and 2. |
| "The decoder closed the connection without sending a valid record" | The proxy dropped RCTC (too slow) or the port belongs to something else. Look at the proxy log (step 2). |

## Do not work around it by connecting to the decoder directly

If a program can't reach the proxy, pointing it at the decoder instead adds another connection to the decoder. The proxy is there so the decoder keeps **one** connection. Three connections (the proxy plus two programs) have been seen to cause dropouts and missed passings. If you have to connect something directly in an emergency, stop the proxy first so the decoder has one client again.

**Refused or timed out?** On a Windows timing laptop, `Test-NetConnection <proxy IP> -Port 5100` says which. *Connection refused* (a quick failure) means the laptop reached the proxy laptop but nothing is listening on that port: wrong port, or the recorder isn't running or isn't sharing. *Timed out* (about 5 seconds) means something drops the traffic: a firewall on the proxy laptop (`firewalld` or `ufw` on Linux), a different network, or Wi-Fi client isolation.

## 1. Does the proxy laptop reach the decoder?

On the proxy laptop:

```bash
ping 192.168.1.50
nc -vz 192.168.1.50 5100        # Windows PowerShell: Test-NetConnection 192.168.1.50 -Port 5100
```

Then read the proxy's log. Docker: `docker compose -f docker-compose.raceday.yml logs recorder`. Installed app: the terminal the `record` command runs in.

- `Connected to 192.168.1.50:5100, writing ...` and the `.dump` file growing means the proxy has the decoder.
- `Connection to ... failed` repeating means the decoder is off, the address is wrong, or **another program already holds the decoder's single connection** (the old timing system, a second recorder, a phone app). Stop the other one.
- If the proxy has no decoder, RCTC gets a connection but no records, which shows as "Connected, but no valid decoder records arrived".

## 2. Is the proxy sharing?

Still on the proxy laptop, look for this line in its log:

```
Re-serving records on port 5100
```

No such line means the proxy was started **without `--listen-port`** (installed app) or the stack isn't the race-day one. Without it the recorder keeps the connection to itself and shares nothing.

**Running the recorder with plain `docker run`?** It must have both `--listen-port=5100` and `-p 5100:5100`. Check what Docker really published with `docker ps` (the PORTS column should show `0.0.0.0:5100->5100/tcp`; empty means nothing is published) and `docker port <container>`. The race-day compose file does this for you, so with `docker-compose.raceday.yml` check `docker compose -f docker-compose.raceday.yml ps` for the same `0.0.0.0:5100->5100/tcp`.

Then connect to your own proxy from the same laptop and watch records scroll:

```bash
nc 127.0.0.1 5100 | cat -v      # lines starting ^A# (status, every 5 s) and ^A@ (passings)
```

The proxy log should print `Client connected: ...` for each connection. **Keep this log open while you try from the timing laptop**: if `Client connected: 192.168.1.x` appears, the network is fine and the fault is in RCTC's settings (step 7). If nothing appears, the connection never arrived (steps 3 to 6).

If it works on the proxy laptop but not from outside, the cause is the network or the firewall, not RCTC.

## 3. Is the proxy listening on the network, not only on this laptop?

The proxy listens on every interface. Check what the laptop itself says (on the proxy laptop):

```bash
ss -ltnp | grep 5100                    # Linux / WSL
netstat -ano | findstr :5100            # Windows
```

You want `0.0.0.0:5100`, `*:5100` or `[::]:5100`. `127.0.0.1:5100` means it is local only.

## 4. From the timing laptop, can you reach the proxy laptop?

```bash
ping 192.168.1.20
nc -vz 192.168.1.20 5100                # PowerShell: Test-NetConnection 192.168.1.20 -Port 5100
```

- **Ping works but the port test fails:** a firewall or a port-forwarding gap (steps 5 and 6). This is the usual case.
- **Ping fails too:** the two laptops are not on the same network. Check both addresses start the same (`192.168.1.x` with netmask `255.255.255.0`), that neither is on a VPN, and that both are on the **same Wi-Fi network**. Some routers and guest networks block device-to-device traffic (**client isolation**, **AP isolation**); join both laptops to the main network, or use a cable or a small switch. Each laptop can also hold two networks (cable and Wi-Fi), so confirm the address you typed is the one on the decoder's network (`ipconfig` or `ip addr`).

## 5. Windows firewall on the proxy laptop

Windows blocks inbound connections by default on the **Public** network profile, and also on Private unless a rule allows the program. If you were ever asked "allow Java / Docker on private and public networks?" and said no or closed it, there is a block rule.

Check the network profile (it must be **Private** or the rule must cover Public):

```powershell
Get-NetConnectionProfile
```

Add a rule for the port (PowerShell as Administrator):

```powershell
New-NetFirewallRule -DisplayName "RCTC decoder proxy" -Direction Inbound -Protocol TCP -LocalPort 5100 -Action Allow -Profile Any
```

Then repeat step 4. If the port test now passes, this was it. As a quick test (not for the track), turn the firewall off for a minute: if it then connects, it is the firewall.

## 6. Docker inside WSL on the proxy laptop (the most likely trap)

If the proxy runs in **Docker in WSL 2**, which is how the race-day compose file is normally used on Windows, there are two networks in play. The container's published port `5100` appears on the **Windows laptop as `localhost:5100`**, but by default WSL 2 sits behind its own NAT, and **other computers on the club network can't reach it at the laptop's address**. It works from the proxy laptop itself (steps 2 and 3 pass) and fails from the timing laptop with "Could not connect", with the Windows firewall rule in place. Docker Desktop with the WSL 2 backend forwards the port to the Windows address by itself, but Docker running **directly in a WSL distribution** (Debian, Ubuntu) does not.

Pick one fix:

**A. Mirrored networking (Windows 11 22H2 or newer, simplest).** Create or edit `C:\Users\<you>\.wslconfig`:

```ini
[wsl2]
networkingMode=mirrored
```

Then run `wsl --shutdown` in PowerShell and start the stack again. WSL now shares the Windows addresses, so the published port is reachable at `192.168.1.20:5100`. Also allow it through Hyper-V's firewall (PowerShell as Administrator):

```powershell
Set-NetFirewallHyperVVMSetting -Name '{40E0AC32-46A5-438A-A0B2-2B479E8F2E90}' -DefaultInboundAction Allow
```

**B. Port proxy (works on any Windows 10 or 11).** Find WSL's address inside the WSL terminal (`hostname -I`, first value, such as `172.20.64.5`), then in an Administrator PowerShell:

```powershell
netsh interface portproxy add v4tov4 listenaddress=0.0.0.0 listenport=5100 connectaddress=172.20.64.5 connectport=5100
```

(Docker's published port means WSL listens on it.) This address **changes each time WSL restarts**, so re-run it after a reboot: `netsh interface portproxy delete v4tov4 listenaddress=0.0.0.0 listenport=5100` first, then add it again with the new address. Check with `netsh interface portproxy show all`. You still need the firewall rule from step 5.

**C. Run the proxy on Windows itself,** with the installed app (`RCTimingControl record --host=192.168.1.50 --listen-port=5100 --out=day.dump`), which has no WSL network in the way. The first time, answer **Allow** on the firewall prompt for both Private and Public networks.

## 7. RCTC's decoder settings on the timing laptop

In **Admin → Decoder**:

- **Host must be the proxy laptop's address** (for example `192.168.1.20`) and the port the proxy shares on (usually 5100). It must **not** be the decoder's own address (the decoder only takes one client and the proxy has it), and not `localhost`.
- The host **`recorder`** works only when RCTC and the recorder run in the *same* Docker Compose stack on the *same* laptop. If RCTC on the timing laptop still says `recorder` from an earlier setup, it can't find it. Use the proxy laptop's IP.
- Protocol is **RC-4 text**, not OpenStint.
- If RCTC itself runs in a container on the timing laptop, `localhost` there means the container, not the laptop. Use the proxy laptop's real address.
- Press **Test Connection** after any change, then **Save**. The badge goes amber then green within a few seconds.

Then check the address RCTC really has: the About page and the log `logs/rctiming.log` (Docker: `docker compose logs app`) show every connect failure with the host and port it tried.

## 8. Other things that bite

- **The proxy's port is busy.** Another program on the proxy laptop (the simulator, an old recorder, RCResults) has 5100. The proxy exits with `Address already in use`. Stop it, or set `PROXY_PORT` and use the new port on both sides.
- **The proxy laptop slept or changed address.** Turn off sleep. Fix its address (a static address or a router reservation) so it does not move after a reboot, because RCTC points at the number.
- **A second client on the same proxy is fine,** but one that falls too far behind is dropped (`Dropping slow client` in the proxy log). RCTC reconnects by itself.
- **Antivirus or "network protection" software** can block inbound connections even with Windows firewall open. Test with it paused.
- **Right IP, wrong laptop.** Two laptops with similar addresses are easy to mix up: confirm on the proxy laptop with `ipconfig` / `ip addr`.

## Collect this if you need help

Send these, taken at the time of the fault:

1. The result of steps 1, 2, 4 and the first part of 6 (the two `nc` or `Test-NetConnection` lines and `ss`/`netstat`).
2. The proxy log (`docker compose -f docker-compose.raceday.yml logs recorder`).
3. RCTC's `logs/rctiming.log` around the failure, and what the Test Connection message said.
4. `ipconfig /all` on both laptops, and whether WSL runs on mirrored or NAT networking (`wsl --status`).
