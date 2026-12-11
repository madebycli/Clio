#!/usr/bin/env bash
# Runs the device cookie tests and the Mihon extension end-to-end test on a running emulator and writes a summary.
#   extension-e2e.sh <project dir> <output dir> <label>
# E2E_PACKAGES and E2E_INDEX name the extensions and the repository index.
set -uo pipefail
PROJECT="$1"
OUT="$2"
LABEL="$3"
mkdir -p "$OUT"
cd "$PROJECT"
# One argument without spaces: the workflow folds the list over several lines.
E2E_PACKAGES="$(printf '%s' "$E2E_PACKAGES" | tr -d ' \n')"

adb logcat -G 16M > /dev/null 2>&1 || true
adb logcat -c || true
adb logcat -v time > "$OUT/logcat.txt" 2>&1 &
LOGCAT_PID=$!

GRADLE=(./gradlew -Dorg.gradle.java.home="$JAVA_HOME" --stacktrace --no-configuration-cache)

"${GRADLE[@]}" connectedDebugAndroidTest \
	-Pandroid.testInstrumentationRunnerArguments.class=io.github.landwarderer.futon.core.network.cookies.AndroidCookieJarDeviceTest \
	2>&1 | tee "$OUT/cookie-tests.log"
COOKIE_RESULT=${PIPESTATUS[0]}
mkdir -p "$OUT/cookie-tests"
cp -R app/build/outputs/androidTest-results/connected/. "$OUT/cookie-tests/" 2>/dev/null || true

"${GRADLE[@]}" connectedDebugAndroidTest \
	-Pandroid.testInstrumentationRunnerArguments.class=io.github.landwarderer.futon.e2e.KeiyoushiExtensionsE2ETest \
	-Pandroid.testInstrumentationRunnerArguments.e2ePackages="$E2E_PACKAGES" \
	-Pandroid.testInstrumentationRunnerArguments.e2eIndex="$E2E_INDEX" \
	2>&1 | tee "$OUT/e2e-test.log"
E2E_RESULT=${PIPESTATUS[0]}
mkdir -p "$OUT/e2e-test"
cp -R app/build/outputs/androidTest-results/connected/. "$OUT/e2e-test/" 2>/dev/null || true

sleep 2
kill "$LOGCAT_PID" 2>/dev/null || true

{
	echo "## $LABEL"
	echo
	echo "Cookie device tests: exit $COOKIE_RESULT. Extension test: exit $E2E_RESULT."
	echo
	echo "### Cookie tests"
	echo
	find "$OUT/cookie-tests" -name '*.xml' -exec grep -hoE '<testcase name="[^"]+"|<failure message="[^"]{0,300}' {} + 2>/dev/null \
		| sed -e 's/<testcase name="/- /' -e 's/<failure message="/  - FAILED: /' || echo "(no results)"
	echo
	echo "### Extensions"
	echo
	echo "| Package | Source | Stage | Outcome | ms | Detail |"
	echo "|---|---|---|---|---|---|"
	grep -h 'ClioE2E' "$OUT/logcat.txt" | sed -n 's/.*result|//p' | while IFS='|' read -r pkg src stage outcome ms detail; do
		echo "| ${pkg#eu.kanade.tachiyomi.extension.} | $src | $stage | $outcome | $ms | ${detail:0:200} |"
	done
	echo
	echo "### Cloudflare log lines"
	echo
	echo '```'
	grep -hE 'MihonNetwork|WebViewClearanceSolver|CloudFlareInterceptor|CloudflareSolve' "$OUT/logcat.txt" \
		| grep -v 'RequestMeta' | grep -iE 'cloudflare|clearance|solve|challenge' | sed -E 's/^[0-9-]+ //' | head -150
	echo '```'
} > "$OUT/summary.md"

if [ "$COOKIE_RESULT" -ne 0 ] || [ "$E2E_RESULT" -ne 0 ]; then
	exit 1
fi
