#!/usr/bin/env bash
set -euo pipefail
# Keep every test mandatory; retry only the exact observed dependency download error.
for attempt in 1 2; do
  log="$RUNNER_TEMP/erkvision-unit-tests-$attempt.log"
  if ./gradlew --no-daemon --console=plain :domain:test :application:test :data:testDebugUnitTest :player:local:testDebugUnitTest :architecture:test :core:testDebugUnitTest --continue 2>&1 | tee "$log"; then
    # TV setup UI tests are a separate app module; the preceding six tasks
    # do not execute them. Keep this focused suite mandatory for setup changes.
    ./gradlew --no-daemon --console=plain :app:tv:testLibreDebugUnitTest \
      --tests 'dev.jdtech.jellyfin.presentation.setup.login.LoginKeyboardTest' \
      --tests 'dev.jdtech.jellyfin.presentation.setup.login.LoginServerButtonFocusTest'
    ./gradlew --no-daemon --console=plain :server:jellyfin:testDebugUnitTest \
      --tests 'dev.jdtech.jellyfin.server.jellyfin.JellyfinPersonalSuggestionsTest'
    exit 0
  else
    result=$?
  fi
  failed_tasks="$(grep -E '^> Task .* FAILED$' "$log" || true)"
  if [ "$attempt" -eq 1 ] &&
     grep -Fq 'Received status code 429 from server' "$log" &&
     grep -Fq 'Could not download nativeruntime-dist-compat-1.0.20.jar' "$log" &&
     [ -n "$failed_tasks" ] &&
     ! grep -Evq '^> Task :(data|player:local|core):hiltAggregateDeps[A-Za-z]*UnitTest FAILED$' <<< "$failed_tasks"; then
    echo "Maven dependency rate limited; one bounded retry after cooldown. No tests waived."
    sleep 60
  else
    exit "$result"
  fi
done
exit 1
