#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
source_folder=app/src/main/java/com/topgun1111/chatresume

python3 - "$work" <<'PY'
import gzip
import random
import sys
from pathlib import Path

from tools.make_update import make_patch

folder = Path(sys.argv[1])
randomizer = random.Random(817)
source = randomizer.randbytes(100_000)
target = b"new header" + source[:5000] + b"changed" + source[5000:-40] + b"new trailer"
patch = make_patch(source, target)
assert len(patch) < len(target) // 10
(folder / "source.apk").write_bytes(source)
(folder / "target.apk").write_bytes(target)
(folder / "patch").write_bytes(patch)
(folder / "bad-patch").write_bytes(gzip.compress(gzip.decompress(patch) + b"trailing"))
PY

cat > "$work/Test.java" <<'JAVA'
package com.topgun1111.chatresume;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

public final class Test {
    public static void main(String[] args) throws Exception {
        String normal = "https://chatgpt.com/c/12345678";
        assert normal.equals(ChatLinks.extract("My thread\n(" + normal + "/?test=1)"));
        assert normal.equals(ChatLinks.extract("https://chat.openai.com/c/12345678#test"));
        String project = "https://chatgpt.com/g/g-p-example-name/c/87654321";
        assert project.equals(ChatLinks.extract(project));
        assert ChatLinks.extract("https://chatgpt.com/share/12345678") == null;
        assert ChatLinks.extract("https://chatgpt.com.example.com/c/12345678") == null;
        assert ChatLinks.extract("https://person@chatgpt.com/c/12345678") == null;
        assert ChatLinks.extract("https://chatgpt.com:5000/c/12345678") == null;
        assert ChatLinks.extract("https://chatgpt.com/c/12345678/../../share/12345678") == null;

        File folder = new File(args[0]);
        File source = new File(folder, "source.apk");
        File expected = new File(folder, "target.apk");
        File reconstructed = new File(folder, "output.apk");
        ApkPatch.apply(source, new File(folder, "patch"), reconstructed, expected.length());
        assert Files.mismatch(expected.toPath(), reconstructed.toPath()) == -1;
        try {
            ApkPatch.apply(source, new File(folder, "bad-patch"), reconstructed, expected.length());
            throw new AssertionError("Accepted trailing patch bytes");
        } catch (IOException expectedFailure) {
            System.out.println("Conversation links and byte-for-byte patch reconstruction passed.");
        }
    }
}
JAVA
javac -d "$work" "$source_folder/ChatLinks.java" "$source_folder/ApkPatch.java" "$work/Test.java"
java -ea -cp "$work" com.topgun1111.chatresume.Test "$work"
