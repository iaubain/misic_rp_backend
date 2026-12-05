# ParkingManager — Deployment & Operations

How the service gets onto the test server, how it's exposed to clients, and how to
diagnose it when something misbehaves. Everything in here is reproducible — the
commands are the exact ones that stood the service up on `misicsrv03` and proved
it reachable through Kong.

Target audience: whoever next has to redeploy, upgrade, or debug the production/test
instance.

---

## 1. Topology

```
                ┌───────────────┐       ┌─────────────────────┐
mobile client → │  Kong (443)   │ ────► │ parking-manager app │
   (TLS)       │  Host-routed  │  HTTP │   (container :9099) │
                └───────────────┘       └─────────────────────┘
                     │                            │
           api-misic.galaxygroup.biz              │
            path /parkingManager/*                │
                                                  │ joins
                                                  ▼
                                        misic-mariadb-11-8-net
                                        (external docker network)
                                                  │
                                                  ▼
                                       misic-mariadb-11-8:3306
                                        user  conductorapp
                                        db    parking_db
```

Key facts, pinned:

- The DC firewall allows only `22`, `20101-20110`, `80`, `443` inbound. **Port
  9099 is NOT reachable from the public internet.** Clients reach the app via
  Kong on 443; Kong proxies to `172.19.0.1:9099` (the docker-bridge gateway).
- MariaDB is **not bundled** in this stack. It runs in a sibling compose
  (`misic-mariadb-11-8`) with its own docker network. Our app container joins
  that network to resolve the DB host by name.
- One image, one container. No horizontal scaling at the compose layer — if
  that's needed later, put a second instance behind the same Kong service and
  Kong will round-robin.

---

## 2. Artifacts

Everything the server needs lives in two places:

| Artifact | Built where | Shipped to |
|---|---|---|
| `dist/parking-manager-<ver>-amd64.tar.gz` | Developer laptop via `docker buildx --platform linux/amd64 --load` | `/home/aubain/parking-manager/` on misicsrv03 |
| `docker-compose.yml` | Checked in at repo root | Same directory |
| `.env` | Hand-filled on the server from `.env.example` | Same directory, **never committed** |

The image itself contains tzdata (Africa/Kigali), curl (debugging), a non-root
runtime user, and container-aware JVM flags. The Dockerfile is the source of
truth — read it before changing JVM options.

---

## 3. First-time deploy

### 3.1 Build the amd64 image (on your laptop)

```bash
docker buildx build --platform linux/amd64 -t parking-manager:0.0.1-amd64 --load .
mkdir -p dist
docker save parking-manager:0.0.1-amd64 | gzip -1 > dist/parking-manager-0.0.1-amd64.tar.gz
shasum -a 256 dist/parking-manager-0.0.1-amd64.tar.gz    # record this; compare after transfer
```

QEMU emulation makes the first build ~2× slower than a native amd64 build. BuildKit
caches aggressively though, so iterative builds are fast.

### 3.2 Ship to the server

```bash
rsync -avP -e "ssh -p 20102" \
  dist/parking-manager-0.0.1-amd64.tar.gz \
  docker-compose.yml \
  .env.example \
  aubain@197.243.20.167:~/parking-manager/
```

`rsync -P` = `--partial --progress` so an interrupted transfer resumes cleanly.
(Common gotcha: zsh paste can turn `\` + newline into `\ ` + newline, which
breaks the continuation. If that happens, use a single-line version.)

### 3.3 Server-side bootstrap

```bash
ssh aubain@197.243.20.167 -p 20102
cd ~/parking-manager

# a. Load the image and tag it so compose picks it up
gunzip -c parking-manager-0.0.1-amd64.tar.gz | docker load
docker tag parking-manager:0.0.1-amd64 parking-manager:0.0.1
docker image inspect parking-manager:0.0.1 --format '{{.Architecture}}'   # -> amd64

# b. Make .env from the template; fill the three <PLACEHOLDER>s
cp .env.example .env
nano .env                     # DB password ×2, IDENTITY_JWT_SERVER_KEY (openssl rand -base64 48)

# c. Confirm the DB's docker network exists (compose requires it, external:true)
docker network ls | grep misic-mariadb-11-8-net

# d. Boot
docker compose up -d
docker compose logs -f app    # watch for "Started ParkingManagerApplication"
```

Expected first-boot time inside the container: ~5 seconds to started, ~10
seconds to docker-health green.

---

## 4. iptables

### 4.1 What we started with

The server already had an iptables ruleset persisted at `/etc/iptables/rules.v4`,
loaded by `netfilter-persistent` at boot. Policy on all chains is `ACCEPT`, with
explicit `-A INPUT ... -j ACCEPT` rules for the allowed ports. There is **no
catch-all DROP**, which matters — it means any port is reachable from the kernel's
POV; the actual gating happens upstream in the data-center firewall.

The relevant lines in `rules.v4`:
```
-A INPUT -p tcp -m multiport --dports 22,20102 ... -j ACCEPT     # SSH (rate-limited)
-A INPUT -p tcp -m tcp --dport 80 -j ACCEPT
-A INPUT -p tcp -m tcp --dport 443 -j ACCEPT
-A INPUT -p tcp -m multiport --dports 20101:20110 -j ACCEPT      # Kong's admin/proxy range
```

### 4.2 What we added

One line, for intent clarity and to protect against a future tightening of the
INPUT policy:

```
-A INPUT -p tcp -m tcp --dport 9099 -j ACCEPT
```

Apply + persist:
```bash
sudo nano /etc/iptables/rules.v4           # add the line in the *filter block
sudo iptables-restore < /etc/iptables/rules.v4
sudo systemctl restart netfilter-persistent
sudo iptables -S INPUT | grep 9099         # verify
```

### 4.3 What we did NOT do, and why

- **No `DOCKER-USER` rules.** FORWARD policy is ACCEPT and we're not restricting
  who can reach published ports — Kong is the only gateway, and the DC blocks
  9099 anyway.
- **No nftables edits.** The 212-line `nft list ruleset` output is entirely
  Docker's own rules (modern Docker uses the nft backend). There is no `inet
  filter` table — a direct `nft add rule inet filter input ...` returns "No such
  file or directory", which confirms it.
- **No ufw / firewalld.** Not installed on this host; the iptables rules are
  authoritative.

### 4.4 The real gating — DC firewall

The data-center allows: `22` (unused for this box), `20102` (SSH), `80`, `443`,
`20101-20110` (Kong). Everything else is silently dropped (SYN timeout, not RST).
That's why we route through Kong on 443 — it's one of the DC-open ports and already
TLS-terminated.

---

## 5. Kong onboarding

### 5.1 Existing patterns in play

Before we added anything, Kong already had routes for other MISIC services. The
pattern is **host-based routing** using `*.galaxygroup.biz` hosts, with `path:
null` on the service and a specific `/path` on the route. API-facing services
use the host `api-misic.galaxygroup.biz`.

Kong admin API is at `http://localhost:20101` on the box (container listens
internally on `:8001`, docker publishes `20101:8001`). Proxy is `0.0.0.0:8000`
HTTP + `0.0.0.0:443 ssl` HTTPS. Cert chain for `api-misic.galaxygroup.biz` is
already present (used by sibling routes).

### 5.2 Registering ParkingManager

**No compose changes needed.** The app publishes `9099:9099` on `0.0.0.0`, so
Kong (which lives on docker bridge `172.19.0.0/16`) can reach it via the docker
host at `172.19.0.1:9099`.

```bash
# a. Service — upstream points at the docker-bridge gateway + our published port
curl -sS -X POST http://localhost:20101/services \
  --data name=parking-manager-srv \
  --data protocol=http \
  --data host=172.19.0.1 \
  --data port=9099 | jq '{id, name, host, port}'

# b. Route — host api-misic.galaxygroup.biz, path /parkingManager, both schemes,
# preserve path so our context-path reaches the app untouched.
curl -sS -X POST http://localhost:20101/services/parking-manager-srv/routes \
  --data name=parking-manager-route \
  --data 'paths[]=/parkingManager' \
  --data 'hosts[]=api-misic.galaxygroup.biz' \
  --data 'protocols[]=http' \
  --data 'protocols[]=https' \
  --data strip_path=false \
  --data preserve_host=false | jq '{id, name, paths, hosts, protocols}'
```

**Resulting public URL base** → `https://api-misic.galaxygroup.biz/parkingManager`

### 5.3 Tear-down

```bash
curl -sS -X DELETE http://localhost:20101/routes/parking-manager-route
curl -sS -X DELETE http://localhost:20101/services/parking-manager-srv
```

### 5.4 Plugins (not yet enabled)

None of the existing MISIC routes have plugins configured in the admin dump.
When we need them (CORS, rate-limit, request-id correlation, key-auth), the shape is:

```bash
# e.g. a basic rate limit on the parking-manager route
curl -sS -X POST http://localhost:20101/routes/parking-manager-route/plugins \
  --data name=rate-limiting \
  --data config.minute=120 \
  --data config.policy=local
```

---

## 6. Verification

Three concentric tests, innermost to outermost. If an outer test fails, go back
a layer — it isolates where the problem is.

```bash
# L1 — app only (on the server)
curl -sS http://localhost:9099/parkingManager/api/v1/payment/config

# L2 — Kong proxy on 8000, Host header spoofed (DNS-independent)
curl -sv -H 'Host: api-misic.galaxygroup.biz' \
  http://localhost:8000/parkingManager/api/v1/payment/config

# L3 — Kong 443 TLS, Host spoofed, cert hostname-match skipped
curl -skv -H 'Host: api-misic.galaxygroup.biz' \
  --resolve api-misic.galaxygroup.biz:443:127.0.0.1 \
  https://api-misic.galaxygroup.biz/parkingManager/api/v1/payment/config

# L4 — from your laptop, real DNS
curl -sv https://api-misic.galaxygroup.biz/parkingManager/api/v1/payment/config
```

Each should return `{"success":true,"data":{"prepaymentEnabled":false},...}`.

For a fuller smoke, copy `smoke_v2.sh` onto the box and point `BASE` at the
public URL; everything else works unchanged.

---

## 7. Diagnostic cookbook

The commands we actually used when debugging the "times out from the laptop but
works locally" puzzle. Keep them handy — most prod puzzles collapse onto 2-3 of
these.

### 7.1 Container health

```bash
docker compose ps                              # service state + health
docker compose logs --tail 200 -f app          # app logs
docker compose exec app sh -c 'ps -ef | head'  # processes inside
docker stats --no-stream parking-manager       # cpu/mem steady state
docker inspect parking-manager --format '{{.State.Health.Status}} {{.State.Health.Log}}'
```

### 7.2 "Is the port bound, and where?"

```bash
sudo ss -tlnp | grep -E ':9099|:9199|:8000|:443|:20101'
```

Columns: Local address — `0.0.0.0:9099` means all interfaces, `127.0.0.1:9099`
means loopback only. The process is docker-proxy, not the JVM — that's normal.

### 7.3 "Is the kernel dropping it, or is it upstream?"

| Symptom | Cause |
|---|---|
| `Connection refused` | Packet reached the server, nothing listens on that port. |
| `Connection timed out` | Packet never got a response — dropped by a firewall somewhere on the path. |
| Immediate RST | Server refuses. Check listen state + iptables REJECT rules. |

Tiered curl to isolate:
```bash
curl -v --max-time 4 http://localhost:9099/                  # layer: in-container
curl -v --max-time 4 http://127.0.0.1:9099/                  # layer: host loopback
curl -v --max-time 4 http://172.19.0.1:9099/                 # layer: docker bridge gw
curl -v --max-time 4 http://<server-public-ip>:9099/         # layer: public NIC (self)
# from laptop:
curl -v --max-time 4 http://<server-public-ip>:9099/         # layer: public, external
```
Find the deepest one that fails — that's your blocker.

### 7.4 iptables / nft forensics

```bash
# Running iptables rules (filter table)
sudo iptables -S INPUT
sudo iptables -S FORWARD
sudo iptables -S DOCKER-USER
sudo iptables -L FORWARD -n -v | head -15     # counters show what's actually matching

# Persisted rules (what will come back on reboot)
sudo cat /etc/iptables/rules.v4

# The full nft picture — more than iptables-save shows if Docker uses nft backend
sudo nft list ruleset | less

# "Which backend is in use?"
sudo update-alternatives --display iptables 2>/dev/null
```

### 7.5 Kong queries

```bash
ADMIN=http://localhost:20101

curl -sS $ADMIN/ | jq '{version, db: .configuration.database}'
curl -sS $ADMIN/services/parking-manager-srv | jq
curl -sS $ADMIN/services/parking-manager-srv/routes | jq '.data[] | {name, paths, hosts}'
curl -sS $ADMIN/services/parking-manager-srv/plugins | jq '.data[] | {name, config}'

# Hit the proxy directly, bypassing DNS, to isolate Kong vs upstream
curl -sv -H 'Host: api-misic.galaxygroup.biz' http://localhost:8000/parkingManager/api/v1/payment/config

# Watch what Kong is logging while you poke it
docker logs -f --since 1m kong-kong-1
```

### 7.6 Docker-level

```bash
# Networks and who's on them
docker network ls
docker network inspect misic-mariadb-11-8-net --format \
  '{{range .Containers}}{{.Name}} -> {{.IPv4Address}}{{"\n"}}{{end}}'

# "Can this container reach that one?"
docker exec parking-manager sh -c 'getent hosts misic-mariadb-11-8 && curl -v --max-time 3 http://misic-mariadb-11-8:3306/ 2>&1 | head'

# All published-port bindings across the daemon
docker ps --format "table {{.Names}}\t{{.Ports}}"
```

### 7.7 JVM-level

The container ships with curl but no JDK tools. If you need a thread dump:
```bash
docker kill -s SIGQUIT parking-manager        # dumps threads to stdout — grab via docker logs
```

For heap: `-XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=/tmp` is set in the
Dockerfile, so OOMs leave a dump at `/tmp/java_pid1.hprof` inside the container.
Copy out with `docker cp parking-manager:/tmp/<file> ./`.

### 7.8 Database connectivity sanity

From the app container:
```bash
docker exec parking-manager sh -c 'getent hosts misic-mariadb-11-8'
# Our image doesn't ship mariadb-client. Quick portcheck without one:
docker exec parking-manager sh -c '(echo > /dev/tcp/misic-mariadb-11-8/3306) 2>&1 && echo open || echo closed'
```
`/dev/tcp/<host>/<port>` is bash's built-in TCP connector.

---

## 8. Operations

### 8.1 Rolling out a new version

```bash
# On your laptop:
docker buildx build --platform linux/amd64 -t parking-manager:0.0.2-amd64 --load .
docker save parking-manager:0.0.2-amd64 | gzip -1 > dist/parking-manager-0.0.2-amd64.tar.gz
rsync -avP -e "ssh -p 20102" dist/parking-manager-0.0.2-amd64.tar.gz aubain@197.243.20.167:~/parking-manager/

# On the server:
cd ~/parking-manager
gunzip -c parking-manager-0.0.2-amd64.tar.gz | docker load
docker tag parking-manager:0.0.2-amd64 parking-manager:0.0.1    # keep the tag compose uses
docker compose up -d                                             # recreates with the new image
docker compose logs -f app
```

Prefer re-tagging over editing the `image:` in compose — less risk of a typo
leaving you on an old image after a reboot.

### 8.2 Rolling back

```bash
docker image ls parking-manager --format '{{.Tag}}  {{.ID}}  {{.CreatedSince}}'
docker tag parking-manager:0.0.1-prev parking-manager:0.0.1   # or whatever the previous tag is
docker compose up -d
```

### 8.3 Stop / start

```bash
docker compose stop            # keeps the container
docker compose start

docker compose down            # removes the container (keeps the network attached by external:true)
docker compose up -d
```

### 8.4 Logs retention

Docker's default is JSON-file driver with unlimited rotation. For a long-lived
box add to `/etc/docker/daemon.json`:
```json
{
  "log-driver": "json-file",
  "log-opts": { "max-size": "50m", "max-file": "5" }
}
```
`sudo systemctl restart docker` after editing. Existing containers need
`docker compose up -d --force-recreate` to pick up the new driver options.

---

## 9. Why things are the way they are

A handful of decisions that'll look wrong until you know the context:

- **Image is 785 MB.** 70% of that is the JVM base (temurin 25 noble). Could
  slim with eclipse-temurin:25-jre-alpine or jlink'd custom runtime — but any
  size gain comes at the cost of glibc/musl surprises and lost debuggability.
  Not worth it until the artifact actually becomes a deploy-time bottleneck.
- **`open-in-view` left at the Spring default (on).** Disabling it is the
  "correct" prod hygiene, but it uncovered a latent lazy-serialization bug on
  the park-out path (ParkingLog → UserSession proxy). Dockerfile has a comment
  flagging it as a follow-up.
- **Hikari pool max = 12.** Set in `.env`. The upstream DB container is sized
  for many consumers, not just us — don't crank this past 25 without talking to
  whoever owns the DB.
- **DB password lives only in `.env` on the server.** Not in dev.env on
  developer laptops (those point at a local DB with a different password), not
  in git, not in the compose. If you lose `.env`, whoever has DB access
  regenerates it and hands it over.
- **JVM `MaxRAMPercentage=75` with a compose `memory: 1g` cap** → effective
  max heap around 768 MB. Bumping the compose cap without bumping the JVM
  flag will under-use the extra memory. They must move together.

---

## 10. Checklist — new server / fresh clone

- [ ] DNS for `api-misic.galaxygroup.biz` points at the box (or add `--resolve` for testing)
- [ ] DC firewall confirmed open on 443 and 20101
- [ ] Docker + docker compose plugin installed and running
- [ ] `misic-mariadb-11-8-net` docker network exists (DB stack is up)
- [ ] `conductorapp` user exists in the DB with privileges on `parking_db`
- [ ] Kong is up and the admin API responds on 20101
- [ ] `~/parking-manager/{docker-compose.yml,.env,parking-manager-*.tar.gz}` present
- [ ] `.env` filled — DB password ×2, `IDENTITY_JWT_SERVER_KEY`
- [ ] Image loaded + tagged `parking-manager:0.0.1`
- [ ] `docker compose up -d` succeeds, health goes green
- [ ] Kong service + route registered
- [ ] L1-L4 verification curls all return `prepaymentEnabled`
