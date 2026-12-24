#!/bin/zsh
# ./build.sh <gradle tasks>: runs Gradle with the project's Java and prints only what matters.
cd "${0:A:h}"; export JAVA_HOME=~/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
log=build/last.log; mkdir -p build; s=$SECONDS
./gradlew "$@" --console=plain -q > $log 2>&1; r=$?
grep -E "^e: |error:|FAILED|What went wrong|AssertionError|Exception:|^Lint found|: (Error|Fatal):" -A2 $log | head -80
echo "exit $r after $((SECONDS-s)) s"; exit $r
