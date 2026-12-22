#!/usr/bin/env bash
# Used by the consumer pilot on a fresh GitHub-hosted Ubuntu runner.
set -euo pipefail
root="$PWD"
suite=${1:?expected sdk or spa}
case "$suite" in
  sdk)
    cd sdk
    npm ci
    cd test/environment
    compose=(docker compose -f docker-compose.yml)
    app=test_dataverse
    bootstrap=test_dataverse_bootstrap
    ;;
  spa)
    cd spa
    npm run build --workspace packages/design-system
    cd dev-env
    cp .env.example .env
    export DATAVERSE_IMAGE_TAG=unstable DATAVERSE_BOOTSTRAP_TIMEOUT=10m
    echo '127.0.0.1 s3.localhost' | sudo tee -a /etc/hosts
    # Reuse the Linux node_modules installed with the SPA lockfile on this runner.
    # The development server uses the same source mounts and Vite config as upstream.
    cat > "$RUNNER_TEMP/spa-override.yml" <<'YAML'
services:
  dev_frontend:
    build: !reset null
    image: node:22-bookworm
    working_dir: /usr/src/app
    command: npm start
    volumes:
      - ../node_modules:/usr/src/app/node_modules
YAML
    compose=(docker compose -f docker-compose-dev.yml -f "$RUNNER_TEMP/spa-override.yml")
    app=dev_dataverse
    bootstrap=dev_dataverse_bootstrap
    ;;
  *) echo "Unknown consumer $suite" >&2; exit 2 ;;
esac

# Keep the SDK's test data and changed server settings out of the SPA run.
# Capture logs before releasing ports, including on bootstrap or test failure.
fixture_dir="$PWD"
finish() {
  cd "$fixture_dir"
  "${compose[@]}" logs --no-color --timestamps > "$root/evidence/$suite-containers.log" 2>&1 || true
  "${compose[@]}" down --volumes --remove-orphans
}
trap finish EXIT
"${compose[@]}" up -d --build --pull missing
for container in "$app" "$bootstrap"; do
  key=app
  if [[ "$container" == "$bootstrap" ]]; then key=configbaker; fi
  image=$(docker inspect --format '{{.Image}}' "$container")
  grep -Fxq "${key}_image_id=$image" "$root/evidence/build-info.txt" || {
    echo "Unexpected image for $container: $image" >&2
    exit 1
  }
done
# bootstrap.sh is a one-shot service. docker wait prints the container exit code.
exit_code=$(timeout 10m docker wait "$bootstrap")
[[ "$exit_code" == 0 ]]
docker logs "$bootstrap" > "$root/evidence/$suite-bootstrap.log" 2>&1
grep -Fq 'your instance has been configured' "$root/evidence/$suite-bootstrap.log"

cd "$root/$suite"
if [[ "$suite" == sdk ]]; then
  SKIP_CONTAINERS=true npm run test:integration -- --json --outputFile="$root/evidence/sdk-results.json"
else
  npm run test:e2e -- --config video=true,screenshotOnRunFailure=true
fi
