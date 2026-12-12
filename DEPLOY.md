# Deploying Lodestar on a Hetzner VPS

Single-server deployment with Docker Compose, Caddy for HTTPS, and nightly backups.

## 1. Provision the server

- Create a Hetzner Cloud server (Ubuntu 24.04). A **CX22** (2 vCPU / 4 GB) is plenty for personal scale.
- Note the public IPv4 address.
- Point your domain's A/AAAA record at the server IP (e.g. `lodestar.day` → `<ip>`).

## 2. Install Docker

```bash
sudo apt-get update
sudo apt-get install -y ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" | sudo tee /etc/apt/sources.list.d/docker.list > /dev/null
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo systemctl enable --now docker
```

## 3. Clone and configure

```bash
git clone https://github.com/guptavis/lodestar.git
cd lodestar
cp .env.example .env
```

Edit `.env` and set the real values:

```dotenv
# production uses Google OAuth — leave SPRING_PROFILES_ACTIVE empty (never "dev")
SPRING_PROFILES_ACTIVE=
APP_BASE_URL=https://lodestar.day
DATABASE_PASSWORD=<strong-random-value>
GOOGLE_CLIENT_ID=...
GOOGLE_CLIENT_SECRET=...
DEEPSEEK_API_KEY=...
SESSION_COOKIE_SECURE=true
```

- `SESSION_COOKIE_SECURE=true` is required because you run behind HTTPS.
- `DATABASE_PASSWORD` is used by both the Postgres container and the API — make it strong.
- Real embeddings are optional; see **§8 Embeddings** below.

## 4. Start the stack

```bash
docker compose up -d --build
```

This starts Postgres (pgvector), the API, and the web app. Flyway creates the schema on first boot.

## 5. TLS with Caddy

Caddy terminates HTTPS and reverse-proxies to the web container on `localhost:3000`. It obtains and renews Let's Encrypt certificates automatically.

```bash
sudo apt-get install -y debian-keyring debian-archive-keyring apt-transport-https curl
curl -1sLf 'https://dl.cloudsmith.io/public/caddy/stable/gpg.key' | sudo gpg --dearmor -o /usr/share/keyrings/caddy-stable-archive-keyring.gpg
curl -1sLf 'https://dl.cloudsmith.io/public/caddy/stable/debian.deb.txt' | sudo tee /etc/apt/sources.list.d/caddy-stable.list
sudo apt-get update
sudo apt-get install -y caddy
```

Edit `/etc/caddy/Caddyfile`:

```caddyfile
lodestar.day {
    reverse_proxy localhost:3000
}
```

Apply:

```bash
sudo systemctl reload caddy
```

## 6. Firewall

Only expose SSH, HTTP, and HTTPS. The app's own ports (8080/3000) stay private.

```bash
sudo ufw allow OpenSSH
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable
```

## 7. Google OAuth redirect URI

In Google Cloud Console (for `https://lodestar.day`):

- Authorized JavaScript origin: `https://lodestar.day`
- Authorized redirect URI: `https://lodestar.day/login/oauth2/code/google`

## 8. Embeddings (optional)

Real embeddings use Ollama locally. To enable on the VPS:

```bash
OLLAMA_BASE_URL=http://ollama:11434 docker compose --profile ollama up -d
docker compose exec ollama ollama pull nomic-embed-text-v1.5
```

Then in `.env` set:

```dotenv
APP_AI_FAKE_EMBEDDING=false
OLLAMA_BASE_URL=http://ollama:11434
```

and restart with `docker compose up -d`. Until then, `APP_AI_FAKE_EMBEDDING=true` uses deterministic fake embeddings (no Ollama needed).

## 9. Backups

Nightly `pg_dump`, gzipped. Copy the files off-host (Hetzner Storage Box, S3, etc.).

```bash
sudo mkdir -p /var/backups/lodestar
sudo tee /etc/cron.d/lodestar-backup > /dev/null <<'EOF'
17 3 * * * root docker compose -f /root/lodestar/compose.yaml exec -T postgres pg_dump -U lodestar lodestar | gzip > /var/backups/lodestar-$(date +\%F).sql.gz
EOF
```

Restore:

```bash
gunzip -c /var/backups/lodestar-YYYY-MM-DD.sql.gz | docker compose -f /root/lodestar/compose.yaml exec -T postgres psql -U lodestar -d lodestar
```

## 10. Update / rollback

```bash
cd /root/lodestar
git pull
docker compose up -d --build
```

To roll back, `git checkout <previous-sha>` then re-run the build.

## Monitoring

- API health (host only): `curl http://localhost:8080/actuator/health`
- Caddy logs: `journalctl -u caddy -f`
- Job/backlog status: query the `jobs` table in Postgres.
