# remove-bg.to

KI-gestützte Hintergrundentfernung als Web-App – unterstützt Batch-Upload, interaktiven Bildeditor, mehrere Ausgabeformate und ein Abo-Modell (Free / Starter / Pro).

## Stack

| Komponente | Technologie |
|---|---|
| Frontend | React 18 + TypeScript + Vite + Tailwind CSS |
| API | Spring Boot 3.3 (Java 21) + SQLite |
| Worker | Python 3.12 + FastAPI + rembg |
| Cache / Queue | Redis 7 |
| Reverse Proxy | Caddy (automatisches HTTPS) |
| Deployment | Docker Compose |

## Projektstruktur

```
remove-bg.to/
├── api/          Spring Boot API (Jobs, Auth, Stripe, Storage)
├── worker/       Python rembg Worker (KI-Modell, Bildverarbeitung)
├── frontend/     React SPA (Upload, Editor, Pricing)
├── Caddyfile     Reverse-Proxy-Konfiguration
├── docker-compose.yml       Lokale Umgebung
├── docker-compose.prod.yml  Produktionsumgebung
└── docker-build.sh          Verwaltungs-Skript
```

## Schnellstart (lokal)

```bash
# 1. Umgebungsvariablen anlegen
cp .env.example .env
# .env anpassen (mind. WORKER_SECRET und JWT_SECRET setzen)

# 2. Alle Services bauen und starten
./docker-build.sh build

# Frontend: http://localhost:3000
# API:      http://localhost:8080
# Worker:   http://localhost:5000
```

> **Hinweis:** Beim ersten Start lädt der Worker das KI-Modell (~170 MB).
> Der Health-Check wartet automatisch bis das Modell bereit ist (bis zu 2 Minuten).

## docker-build.sh – Verwaltungs-Skript

```bash
./docker-build.sh build          # Lokal neu bauen + starten
./docker-build.sh build:prod     # Produktion neu bauen + starten
./docker-build.sh up             # Lokal starten (ohne Neubau)
./docker-build.sh up:prod        # Produktion starten (ohne Neubau)
./docker-build.sh down           # Alle Container stoppen
./docker-build.sh restart [svc]  # Container neu starten
./docker-build.sh logs [svc]     # Logs anzeigen (z.B. api, worker, frontend)
./docker-build.sh ps             # Container-Status anzeigen
./docker-build.sh shell [svc]    # Shell in Container öffnen
./docker-build.sh clean          # Container + Images entfernen (Volumes bleiben)
./docker-build.sh clean:all      # Alles entfernen inkl. Volumes (⚠ Daten weg!)
./docker-build.sh prune          # Nicht verwendete Docker-Ressourcen entfernen
```

## Lokale Entwicklung (ohne Docker)

### Worker
```bash
cd worker
pip install -r requirements.txt
MODEL_NAME=isnet-general-use WORKER_SECRET=dev uvicorn main:app --reload --port 5000
```

### API
```bash
cd api
mvn spring-boot:run
# Konfiguration über .env oder application.yml
```

### Frontend
```bash
cd frontend
npm install
npm run dev   # http://localhost:5173, proxied /api → localhost:8080
```

## Upload-Formate

| Format | Unterstützt |
|---|---|
| JPG / JPEG | ✓ |
| PNG | ✓ |
| WebP | ✓ |
| HEIC / HEIF (iPhone) | ✓ |

## Download-Formate

| Format | Beschreibung |
|---|---|
| PNG | Transparenter Hintergrund (Standard) |
| WebP | Kleiner, transparent, modern |
| JPG | Weißer Hintergrund, kleinste Datei |

## API-Endpunkte

| Method | Path | Beschreibung |
|---|---|---|
| POST | `/api/v1/jobs` | Job erstellen (multipart, bis zu 10 Dateien) |
| GET | `/api/v1/jobs/{id}` | Jobstatus abfragen |
| GET | `/api/v1/jobs/{id}/files/{fileId}` | Ergebnis-PNG herunterladen |
| GET | `/api/v1/jobs/{id}/files/{fileId}/hd` | HD-Ergebnis (Pro) herunterladen |
| GET | `/api/v1/jobs/{id}/archive` | Alle Ergebnisse als ZIP |
| DELETE | `/api/v1/jobs/{id}` | Job manuell löschen |
| POST | `/api/v1/auth/register` | Registrierung |
| POST | `/api/v1/auth/login` | Login (JWT-Cookie) |
| POST | `/api/v1/auth/logout` | Logout |
| GET | `/api/v1/auth/me` | Eigenes Profil |
| GET | `/actuator/health` | Health-Check API |
| GET | `/health` | Health-Check Worker |

## Konfiguration

### API – Wichtige Umgebungsvariablen

| Variable | Standard | Beschreibung |
|---|---|---|
| `WORKER_URL` | `http://worker:5000` | Worker-Adresse |
| `WORKER_SECRET` | – | Geteiltes Secret API ↔ Worker |
| `JWT_SECRET` | – | Signierungsschlüssel für JWT-Tokens |
| `APP_ALLOWED_ORIGINS` | – | CORS-Domains (kommasepariert) |
| `APP_JPA_DDL_AUTO` | `update` | Hibernate DDL-Modus (`update` für SQLite) |
| `APP_JOBS_POOL_SIZE` | `4` | Parallele Worker-Threads |
| `STORAGE_PATH` | `/tmp/rembg-storage` | Ablageort für Job-Dateien |
| `REDIS_HOST` | `redis` | Redis-Hostname |
| `STRIPE_SECRET_KEY` | – | Stripe API Key |
| `STRIPE_WEBHOOK_SECRET` | – | Stripe Webhook-Secret |

Der Stripe-Webhook (`/api/v1/stripe/webhook`) braucht diese Events: `checkout.session.completed`,
`customer.subscription.updated`, `customer.subscription.deleted`,
`customer.subscription.pending_update_applied` und `customer.subscription.pending_update_expired`.

### Worker – Wichtige Umgebungsvariablen

| Variable | Standard | Beschreibung |
|---|---|---|
| `MODEL_NAME` | `isnet-general-use` | rembg-Modell |
| `WORKER_SECRET` | – | Muss mit API übereinstimmen |
| `MAX_DIM_FREE` | `1500` | Max. Bildgröße (Free) in Pixeln |
| `MAX_DIM_PRO` | `2500` | Max. Bildgröße (Pro) in Pixeln |

### Empfohlene Modelle

| Modell | Qualität | RAM-Bedarf | Empfehlung |
|---|---|---|---|
| `isnet-general-use` | Gut | ~2 GB | Standard, stabil |
| `birefnet-general` | Sehr gut | ~6 GB | Nur auf Servern mit ≥8 GB RAM |

## Job-Lebenszyklus & Cleanup

- Jobs werden **30 Minuten** nach Erstellung automatisch gelöscht (TTL konfigurierbar)
- Der Cleanup-Scheduler läuft alle **5 Minuten**
- Nach einem API-Neustart scannt der Scheduler das Dateisystem und löscht auch **verwaiste Verzeichnisse** (Dateien, die nicht mehr in der In-Memory-Map stehen)

## Produktions-Deployment

```bash
# Auf dem Server:
cd /opt/remove-bg.to
git pull
./docker-build.sh build:prod
```

### Erstkonfiguration Server

```bash
# Swap anlegen (empfohlen bei <8 GB RAM)
fallocate -l 4G /swapfile && chmod 600 /swapfile
mkswap /swapfile && swapon /swapfile
echo '/swapfile none swap sw 0 0' >> /etc/fstab

# .env anlegen
cp .env.example .env
nano .env   # Secrets eintragen

# Starten
./docker-build.sh build:prod
```

## Security-Hinweise

- `WORKER_SECRET` und `JWT_SECRET` mit starken Zufallswerten belegen
- `APP_ALLOWED_ORIGINS` auf die eigene Domain beschränken
- `APP_SWAGGER_ENABLED=false` in Produktion (Standard)
- `JWT_COOKIE_SECURE=true` und `JWT_COOKIE_SAME_SITE=Strict` in Produktion
- Worker ist **nicht** öffentlich erreichbar (kein Port in `docker-compose.prod.yml` exponiert)
- SQLite erfordert `APP_JPA_DDL_AUTO=update` (kein `validate` – Hibernate erkennt SQLite-Typen nicht korrekt)
