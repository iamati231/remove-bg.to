#!/usr/bin/env bash
# =============================================================================
# docker-build.sh — Docker-Verwaltung für remove-bg.to
# =============================================================================
# Verwendung: ./docker-build.sh [BEFEHL] [OPTIONEN]
#
# Befehle:
#   up        Container starten (lokal)
#   up:prod   Container starten (Production)
#   down      Container stoppen
#   build     Neu bauen + starten (lokal)
#   build:prod Neu bauen + starten (Production)
#   restart   Container neu starten
#   logs      Logs anzeigen [service]
#   ps        Container-Status anzeigen
#   clean     Container + Images entfernen (Volumes bleiben)
#   clean:all Container + Images + Volumes entfernen (⚠ Daten weg!)
#   volumes   Volumes anzeigen
#   shell     Shell in Container öffnen [service]
#   prune     Nicht verwendete Docker-Ressourcen entfernen
# =============================================================================

set -euo pipefail

# ── Farben ────────────────────────────────────────────────────────────────────
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
CYAN='\033[0;36m'
BOLD='\033[1m'
NC='\033[0m'

COMPOSE_LOCAL="docker-compose.yml"
COMPOSE_PROD="docker-compose.prod.yml"

# ── Hilfsfunktionen ───────────────────────────────────────────────────────────
info()    { echo -e "${BLUE}ℹ ${NC}$*"; }
success() { echo -e "${GREEN}✓ ${NC}$*"; }
warn()    { echo -e "${YELLOW}⚠ ${NC}$*"; }
error()   { echo -e "${RED}✗ ${NC}$*"; exit 1; }

confirm() {
  echo -e "${YELLOW}⚠ $1${NC}"
  read -r -p "  Fortfahren? [j/N] " response
  [[ "${response,,}" == "j" ]] || { echo "Abgebrochen."; exit 0; }
}

compose_cmd() {
  local file="$1"; shift
  docker compose -f "$file" "$@"
}

print_header() {
  echo -e "\n${BOLD}${CYAN}╔══════════════════════════════════════╗${NC}"
  echo -e "${BOLD}${CYAN}║   remove-bg.to  Docker-Verwaltung    ║${NC}"
  echo -e "${BOLD}${CYAN}╚══════════════════════════════════════╝${NC}\n"
}

print_help() {
  print_header
  echo -e "${BOLD}Verwendung:${NC} ./docker-build.sh [BEFEHL] [OPTIONEN]\n"
  echo -e "${BOLD}${GREEN}Start & Build:${NC}"
  echo -e "  ${CYAN}up${NC}            Lokal starten (ohne Neubau)"
  echo -e "  ${CYAN}up:prod${NC}       Production starten (ohne Neubau)"
  echo -e "  ${CYAN}build${NC}         Lokal neu bauen + starten"
  echo -e "  ${CYAN}build:prod${NC}    Production neu bauen + starten"
  echo -e "  ${CYAN}restart${NC}       Alle Container neu starten"
  echo -e "  ${CYAN}restart [svc]${NC} Einzelnen Service neu starten"
  echo ""
  echo -e "${BOLD}${GREEN}Monitoring:${NC}"
  echo -e "  ${CYAN}ps${NC}            Container-Status anzeigen"
  echo -e "  ${CYAN}logs${NC}          Logs aller Services (follow)"
  echo -e "  ${CYAN}logs [svc]${NC}    Logs eines Services (z.B. api, worker, frontend)"
  echo -e "  ${CYAN}shell [svc]${NC}   Shell in Container öffnen"
  echo ""
  echo -e "${BOLD}${GREEN}Stoppen & Bereinigen:${NC}"
  echo -e "  ${CYAN}down${NC}          Container stoppen + entfernen"
  echo -e "  ${CYAN}clean${NC}         Container, Images entfernen ${YELLOW}(Volumes bleiben)${NC}"
  echo -e "  ${CYAN}clean:all${NC}     Alles entfernen inkl. Volumes ${RED}(⚠ Daten weg!)${NC}"
  echo -e "  ${CYAN}volumes${NC}       Alle Volumes anzeigen"
  echo -e "  ${CYAN}prune${NC}         Nicht verwendete Docker-Ressourcen entfernen"
  echo ""
  echo -e "${BOLD}Beispiele:${NC}"
  echo -e "  ${CYAN}./docker-build.sh build${NC}          # Lokal neu bauen"
  echo -e "  ${CYAN}./docker-build.sh logs api${NC}       # API-Logs verfolgen"
  echo -e "  ${CYAN}./docker-build.sh shell worker${NC}   # Shell im Worker"
  echo -e "  ${CYAN}./docker-build.sh clean:all${NC}      # Alles zurücksetzen"
  echo ""
}

interactive_menu() {
  print_header
  echo -e "${BOLD}${GREEN} Start & Build${NC}"
  echo -e "  ${CYAN}[1]${NC}  Lokal bauen + starten"
  echo -e "  ${CYAN}[2]${NC}  Production bauen + starten"
  echo -e "  ${CYAN}[3]${NC}  Lokal starten (ohne Neubau)"
  echo -e "  ${CYAN}[4]${NC}  Production starten (ohne Neubau)"
  echo ""
  echo -e "${BOLD}${GREEN} Monitoring${NC}"
  echo -e "  ${CYAN}[5]${NC}  Container-Status anzeigen"
  echo -e "  ${CYAN}[6]${NC}  Logs aller Services"
  echo -e "  ${CYAN}[7]${NC}  Logs eines Services"
  echo -e "  ${CYAN}[8]${NC}  Shell in Container öffnen"
  echo ""
  echo -e "${BOLD}${GREEN} Stoppen & Bereinigen${NC}"
  echo -e "  ${CYAN}[9]${NC}  Container stoppen"
  echo -e "  ${CYAN}[10]${NC} Container neu starten"
  echo -e "  ${CYAN}[11]${NC} Container + Images entfernen ${YELLOW}(Volumes bleiben)${NC}"
  echo -e "  ${CYAN}[12]${NC} Alles entfernen inkl. Volumes ${RED}(⚠ Daten weg!)${NC}"
  echo -e "  ${CYAN}[13]${NC} Volumes anzeigen"
  echo -e "  ${CYAN}[14]${NC} Nicht verwendete Ressourcen entfernen (prune)"
  echo ""
  echo -e "  ${CYAN}[0]${NC}  Beenden"
  echo ""
  read -r -p "$(echo -e "${BOLD}Auswahl:${NC} ")" choice

  case "$choice" in
    1)  cmd_build ;;
    2)  cmd_build_prod ;;
    3)  cmd_up ;;
    4)  cmd_up_prod ;;
    5)  cmd_ps ;;
    6)  cmd_logs "" ;;
    7)
        read -r -p "  Service (api / worker / frontend / redis / caddy): " svc
        cmd_logs "$svc"
        ;;
    8)
        read -r -p "  Service (api / worker / frontend / redis / caddy): " svc
        cmd_shell "$svc"
        ;;
    9)  cmd_down ;;
    10)
        read -r -p "  Service (leer = alle): " svc
        cmd_restart "$svc"
        ;;
    11) cmd_clean ;;
    12) cmd_clean_all ;;
    13) cmd_volumes ;;
    14) cmd_prune ;;
    0)  echo "Tschüss!"; exit 0 ;;
    *)  error "Ungültige Auswahl: '$choice'" ;;
  esac
}

# ── Befehle ───────────────────────────────────────────────────────────────────
cmd_up() {
  info "Starte lokale Container..."
  compose_cmd "$COMPOSE_LOCAL" up -d
  success "Container gestartet."
  compose_cmd "$COMPOSE_LOCAL" ps
}

cmd_up_prod() {
  info "Starte Production-Container..."
  compose_cmd "$COMPOSE_PROD" up -d
  success "Container gestartet."
  compose_cmd "$COMPOSE_PROD" ps
}

cmd_build() {
  info "Baue und starte lokale Container..."
  compose_cmd "$COMPOSE_LOCAL" up -d --build
  success "Build abgeschlossen."
  compose_cmd "$COMPOSE_LOCAL" ps
}

cmd_build_prod() {
  info "Baue und starte Production-Container..."
  compose_cmd "$COMPOSE_PROD" up -d --build
  success "Build abgeschlossen."
  compose_cmd "$COMPOSE_PROD" ps
}

cmd_down() {
  info "Stoppe und entferne Container..."
  compose_cmd "$COMPOSE_LOCAL" down 2>/dev/null || true
  compose_cmd "$COMPOSE_PROD" down 2>/dev/null || true
  success "Container gestoppt."
}

cmd_restart() {
  local service="${1:-}"
  if [[ -n "$service" ]]; then
    info "Starte '$service' neu..."
    compose_cmd "$COMPOSE_LOCAL" restart "$service" 2>/dev/null || \
    compose_cmd "$COMPOSE_PROD" restart "$service" 2>/dev/null || true
  else
    info "Starte alle Container neu..."
    compose_cmd "$COMPOSE_LOCAL" restart 2>/dev/null || true
    compose_cmd "$COMPOSE_PROD" restart 2>/dev/null || true
  fi
  success "Neustart abgeschlossen."
}

cmd_ps() {
  echo -e "\n${BOLD}Container-Status:${NC}"
  docker ps -a --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}" | \
    grep -E "^(NAMES|remove-bgto)" || docker ps -a
}

cmd_logs() {
  local service="${1:-}"
  if [[ -n "$service" ]]; then
    info "Logs für '$service' (Ctrl+C zum Beenden):"
    # Prüfe ob lokal oder prod läuft
    if docker ps --format '{{.Names}}' | grep -q "remove-bgto-${service}-1"; then
      docker logs -f "remove-bgto-${service}-1"
    else
      error "Container 'remove-bgto-${service}-1' nicht gefunden. Verfügbar:"
      docker ps --format '  {{.Names}}'
    fi
  else
    info "Logs aller Services (Ctrl+C zum Beenden):"
    compose_cmd "$COMPOSE_LOCAL" logs -f 2>/dev/null || \
    compose_cmd "$COMPOSE_PROD" logs -f 2>/dev/null
  fi
}

cmd_shell() {
  local service="${1:-}"
  [[ -z "$service" ]] && error "Service angeben: ./docker-build.sh shell [api|worker|frontend|redis]"
  local container="remove-bgto-${service}-1"
  if ! docker ps --format '{{.Names}}' | grep -q "^${container}$"; then
    error "Container '$container' läuft nicht."
  fi
  info "Öffne Shell in '$container'..."
  # Versuche bash, dann sh
  docker exec -it "$container" bash 2>/dev/null || docker exec -it "$container" sh
}

cmd_volumes() {
  echo -e "\n${BOLD}Docker Volumes:${NC}"
  docker volume ls --format "table {{.Name}}\t{{.Driver}}\t{{.Mountpoint}}" | \
    grep -E "^(VOLUME|remove-bgto)" || docker volume ls
  echo ""
  echo -e "${BOLD}Volume-Größen:${NC}"
  docker system df -v 2>/dev/null | grep -A 100 "Local Volumes" | head -20 || true
}

cmd_clean() {
  confirm "Container und Images werden entfernt. Volumes (Daten) bleiben erhalten."
  info "Stoppe Container..."
  compose_cmd "$COMPOSE_LOCAL" down --rmi local 2>/dev/null || true
  compose_cmd "$COMPOSE_PROD" down --rmi local 2>/dev/null || true
  success "Container und lokale Images entfernt. Volumes sind noch vorhanden."
}

cmd_clean_all() {
  confirm "⚠ ALLE Container, Images UND Volumes werden gelöscht! Datenbank, Modell-Cache und Storage gehen verloren!"
  info "Stoppe und entferne alles..."
  compose_cmd "$COMPOSE_LOCAL" down -v --rmi local 2>/dev/null || true
  compose_cmd "$COMPOSE_PROD" down -v --rmi local 2>/dev/null || true
  success "Alles entfernt. Nächster Start lädt alle Daten neu."
}

cmd_prune() {
  confirm "Nicht verwendete Docker-Ressourcen (gestoppte Container, ungetaggte Images, Build-Cache) werden entfernt."
  docker system prune -f
  success "Bereinigung abgeschlossen."
  docker system df
}

# ── Einstiegspunkt ────────────────────────────────────────────────────────────
main() {
  local cmd="${1:-}"
  local arg="${2:-}"

  # Kein Argument → interaktives Menü
  if [[ -z "$cmd" ]]; then
    interactive_menu
    return
  fi

  case "$cmd" in
    up)           cmd_up ;;
    up:prod)      cmd_up_prod ;;
    build)        cmd_build ;;
    build:prod)   cmd_build_prod ;;
    down)         cmd_down ;;
    restart)      cmd_restart "$arg" ;;
    ps|status)    cmd_ps ;;
    logs)         cmd_logs "$arg" ;;
    shell)        cmd_shell "$arg" ;;
    volumes)      cmd_volumes ;;
    clean)        cmd_clean ;;
    clean:all)    cmd_clean_all ;;
    prune)        cmd_prune ;;
    help|--help|-h) print_help ;;
    *)            error "Unbekannter Befehl: '$cmd'. Hilfe: ./docker-build.sh help" ;;
  esac
}

main "$@"
