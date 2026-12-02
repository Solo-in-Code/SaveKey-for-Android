#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-or-later
# Fails unless the cross-check test Gradle just ran was really run: a test whose folder
# variable is missing is skipped, and Gradle would still report success.
set -euo pipefail
report=core/build/test-results/test/TEST-io.github.soloincode.savekey.core.CrossCheckTest.xml
grep -o '<testsuite [^>]*>' "$report"
grep -q 'tests="1"' "$report" && grep -q 'skipped="0"' "$report" && grep -q 'failures="0"' "$report" || {
    echo "::error::The Android cross-check test did not run (skipped or missing)."
    exit 1
}
