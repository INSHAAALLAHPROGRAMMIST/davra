#!/usr/bin/env bash
# Compiles and runs the Android-free parts of the fork with a plain JDK.
set -euo pipefail
cd "$(dirname "$0")/../.."
fork=TMessagesProj/src/main/java/org/telegram/fork
out=$(mktemp -d)
javac -encoding UTF-8 -d "$out" \
    "$fork/KeyValue.java" "$fork/PinVault.java" "$fork/AccountBook.java" "$fork/AccountOrder.java" "$fork/UzbekLetters.java" "$fork/CleanPolicy.java" "$fork/ApkGuard.java" "$fork/close/CloseBook.java" "$fork/close/CloseBackup.java" "$fork/tools/AlbumPaging.java" "$fork/tools/ExportText.java" \
    .github/fork/ForkLogicTest.java
java -ea -cp "$out" ForkLogicTest
