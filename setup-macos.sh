#!/bin/bash
# ScrimMate — macOS setup without Docker.
#
# Installs Java 21 and PostgreSQL + PostGIS via Homebrew, creates the database,
# and starts the API. Safe to re-run; it skips anything already installed.

set -e

BOLD='\033[1m'; GREEN='\033[0;32m'; YELLOW='\033[0;33m'; RED='\033[0;31m'; OFF='\033[0m'
step() { echo -e "\n${BOLD}==> $1${OFF}"; }
ok()   { echo -e "${GREEN}✓${OFF} $1"; }
warn() { echo -e "${YELLOW}!${OFF} $1"; }
die()  { echo -e "${RED}✗ $1${OFF}"; exit 1; }

cd "$(dirname "$0")"

# ---------------------------------------------------------------- Homebrew
step "Checking Homebrew"
if ! command -v brew >/dev/null 2>&1; then
  warn "Homebrew not found. Install it first by pasting this line, then re-run me:"
  echo '  /bin/bash -c "$(curl -fsSL https://raw.githubusercontent.com/Homebrew/install/HEAD/install.sh)"'
  exit 1
fi
ok "Homebrew $(brew --version | head -1 | cut -d' ' -f2)"

# ---------------------------------------------------------------- Java 21
step "Checking Java 21"
if /usr/libexec/java_home -v 21 >/dev/null 2>&1; then
  ok "Java 21 already installed"
else
  warn "Installing Temurin 21 (this takes a couple of minutes)…"
  brew install --cask temurin@21
fi
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
ok "JAVA_HOME=$JAVA_HOME"

# ---------------------------------------------------------------- PostGIS
step "Checking PostgreSQL + PostGIS"
if brew list postgis >/dev/null 2>&1; then
  ok "PostGIS already installed"
else
  warn "Installing PostGIS (pulls PostgreSQL with it — a few minutes)…"
  brew install postgis
fi

# Whichever postgresql@NN version Homebrew linked as a postgis dependency.
PG_FORMULA=$(brew deps postgis 2>/dev/null | grep -m1 '^postgresql@' || echo "")
[ -z "$PG_FORMULA" ] && PG_FORMULA=$(brew list --formula | grep -m1 '^postgresql@' || echo "")
[ -z "$PG_FORMULA" ] && die "Couldn't find a postgresql@NN formula. Run: brew install postgresql@16 postgis"
ok "Using $PG_FORMULA"

export PATH="$(brew --prefix)/opt/$PG_FORMULA/bin:$PATH"

step "Starting PostgreSQL"
brew services start "$PG_FORMULA" >/dev/null 2>&1 || true
for i in $(seq 1 30); do
  pg_isready -q 2>/dev/null && break
  sleep 1
done
pg_isready -q 2>/dev/null || die "PostgreSQL didn't come up. Try: brew services restart $PG_FORMULA"
ok "PostgreSQL is running"

# ---------------------------------------------------------------- Database
step "Creating the scrimmate database"
psql -d postgres -tAc "SELECT 1 FROM pg_roles WHERE rolname='scrimmate'" | grep -q 1 \
  || psql -d postgres -q -c "CREATE ROLE scrimmate LOGIN PASSWORD 'scrimmate' SUPERUSER;"
ok "Role 'scrimmate' ready"

psql -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='scrimmate'" | grep -q 1 \
  || createdb -O scrimmate scrimmate
ok "Database 'scrimmate' ready"

# Flyway also does this, but failing here gives a far clearer error message
# than a migration failing three steps later.
psql -d scrimmate -q -c "CREATE EXTENSION IF NOT EXISTS postgis;" \
  || die "Could not enable PostGIS. Is the postgis formula installed?"
psql -d scrimmate -q -c "CREATE EXTENSION IF NOT EXISTS pg_trgm;"
ok "PostGIS + pg_trgm enabled"

# ---------------------------------------------------------------- Backend
step "Building and starting the API"
echo "First run downloads all Maven dependencies — expect 3-5 minutes of output."
echo ""
echo -e "${BOLD}When you see 'Started ScrimMateApplication', open a SECOND terminal and run:${OFF}"
echo "    cd $(pwd)/frontend && npm install && npm run dev"
echo ""
echo -e "${BOLD}Then open http://localhost:5173${OFF}"
echo "    demo@scrimmate.app  / demo1234    (player)"
echo "    admin@scrimmate.app / admin1234   (moderation queue)"
echo ""

cd backend
export SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/scrimmate"
export SPRING_DATASOURCE_USERNAME="scrimmate"
export SPRING_DATASOURCE_PASSWORD="scrimmate"
export APP_JWT_SECRET="local-dev-secret-not-for-production-min-32-bytes"
export APP_CORS_ALLOWED_ORIGINS="http://localhost:5173"

./mvnw spring-boot:run
