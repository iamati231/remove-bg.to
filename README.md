# remove-bg.to

Web-App zur automatischen Hintergrundentfernung mit [rembg](https://pypi.org/project/rembg/).

## Stack

| Komponente | Technologie |
|---|---|
| Frontend | React 18 + TypeScript + Vite + Tailwind CSS |
| API | Spring Boot 3.3 (Java 21) |
| Worker | Python 3.12 + FastAPI + rembg 2.0.73 |
| Deployment | Docker Compose |

## Schnellstart

```bash
# 1. Umgebungsvariablen anlegen (optional)
cp .env.example .env

# 2. Alle Services bauen und starten
docker compose up --build

# Frontend: http://localhost:3000
# API:      http://localhost:8080
# Worker:   http://localhost:5000
```

> **Hinweis:** Beim ersten Start lädt der Worker das KI-Modell (~170 MB).
> Der Health-Check wartet automatisch bis das Modell bereit ist.

## Lokale Entwicklung (ohne Docker)

### Worker
```bash
cd worker
pip install -r requirements.txt
MODEL_NAME=birefnet-general-lite uvicorn main:app --reload --port 5000
```

### API
```bash
cd api
mvn spring-boot:run -Dspring-boot.run.arguments="--app.worker.url=http://localhost:5000"
```

### Frontend
```bash
cd frontend
npm install
npm run dev   # läuft auf http://localhost:3000, proxied /api → localhost:8080
```

## API-Endpunkte

| Method | Path | Beschreibung |
|---|---|---|
| POST | `/api/v1/jobs` | Job erstellen (multipart, max. 5 Dateien) |
| GET | `/api/v1/jobs/{id}` | Jobstatus abfragen |
| GET | `/api/v1/jobs/{id}/files/{fileId}` | Einzelne PNG herunterladen |
| GET | `/api/v1/jobs/{id}/archive` | Alle Ergebnisse als ZIP |
| DELETE | `/api/v1/jobs/{id}` | Job manuell löschen |
| GET | `/actuator/health` | Health-Check API |
| GET | `/health` | Health-Check Worker |

## Konfiguration (application.yml)

```yaml
app:
  worker.url: http://worker:5000   # Worker-URL
  jobs:
    max-files-per-job: 5           # Max. Dateien pro Job
    ttl-minutes: 30                # Automatisches Löschen nach X Minuten
  storage.path: /tmp/rembg-storage # Temporärer Speicherort
```

## Produktionsstatus

Dieses Projekt implementiert den MVP laut Anforderungsdokumentation.
Vor einem Go-Live sind die Gates GL-01 bis GL-08 zu erfüllen (siehe Dokumentation).


## Security-Hinweise für Produktion

- Setze `APP_ALLOWED_ORIGINS` auf die erlaubten Frontend-Domains (kommasepariert).
- Lasse `APP_SWAGGER_ENABLED=false`, außer in internen Staging-Umgebungen.
- Setze einen starken `JWT_SECRET` über Umgebungsvariablen.
- Nutze in Produktion `APP_JPA_DDL_AUTO=validate` (oder `none`) statt automatischer Schema-Updates.
- Setze `APP_TRUSTED_PROXIES` auf die IPs deines Reverse-Proxys, damit `X-Forwarded-For` nicht spoofbar ist.
