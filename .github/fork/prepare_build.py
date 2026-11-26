"""Puts the owner's own keys and package name into the checkout. Runs only on the build machine.

All values come from environment variables; none of them is printed.
"""
import base64
import json
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OFFICIAL = "org.telegram.messenger"
REQUIRED = ["TELEGRAM_API_ID", "TELEGRAM_API_HASH", "APP_PACKAGE", "KEYSTORE_BASE64",
            "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD", "GOOGLE_SERVICES_JSON"]


def fail(message):
    sys.exit("prepare_build: " + message)


def edit(relative, pattern, replacement, expected=None):
    path = ROOT / relative
    text = path.read_text(encoding="utf-8")
    new, count = re.subn(pattern, lambda match: replacement, text)
    if count == 0 or expected is not None and count != expected:
        fail(f"{relative}: pattern matched {count} time(s)")
    path.write_text(new, encoding="utf-8")


def fit_small_runner():
    """64-bit ARM only, and a Gradle heap that leaves room for the native compiler on an 8 GB machine."""
    # 64-bit ARM only: a quarter of the native build time and disk space.
    every_abi = r'abiFilters "armeabi-v7a", "arm64-v8a", "x86", "x86_64"'
    edit("TMessagesProj_App/build.gradle", every_abi, 'abiFilters "arm64-v8a"', 2)
    edit("TMessagesProj/build.gradle", r"(?m)^    defaultConfig \{$",
         '    defaultConfig {\n        ndk {\n            abiFilters "arm64-v8a"\n        }', 1)
    edit("gradle.properties", r"(?m)^org\.gradle\.jvmargs=.*$",
         "org.gradle.jvmargs=-Xmx5g -XX:MaxMetaspaceSize=1g", 1)
    edit("gradle.properties", r"(?m)^org\.gradle\.parallel=true$", "org.gradle.parallel=false", 1)


def main():
    if sys.argv[1:] == ["--check"]:
        # compile check: the sample api_id, test key and test Firebase file of the public sources stay as they are
        fit_small_runner()
        print("prepare_build: ready for a compile check")
        return
    missing = [name for name in REQUIRED if not os.environ.get(name, "").strip()]
    if missing:
        fail("missing secrets: " + ", ".join(missing))
    env = {name: os.environ[name].strip() for name in REQUIRED}

    package = env["APP_PACKAGE"]
    if not re.fullmatch(r"[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+", package):
        fail("APP_PACKAGE is not a valid Android package name")
    if package.startswith("org.telegram"):
        fail("APP_PACKAGE must be your own name, not Telegram's")
    if not env["TELEGRAM_API_ID"].isdigit() or not re.fullmatch(r"[0-9a-f]{32}", env["TELEGRAM_API_HASH"]):
        fail("TELEGRAM_API_ID / TELEGRAM_API_HASH have an unexpected form")

    build_vars = "TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java"
    edit(build_vars, r"public static int APP_ID = \d+;", f"public static int APP_ID = {env['TELEGRAM_API_ID']};", 1)
    edit(build_vars, r'public static String APP_HASH = "[^"]*";',
         f'public static String APP_HASH = "{env["TELEGRAM_API_HASH"]}";', 1)

    (ROOT / "TMessagesProj/config/release.keystore").write_bytes(base64.b64decode(env["KEYSTORE_BASE64"]))
    for key, value in (("APP_PACKAGE", package), ("RELEASE_STORE_PASSWORD", env["KEYSTORE_PASSWORD"]),
                       ("RELEASE_KEY_ALIAS", env["KEY_ALIAS"]), ("RELEASE_KEY_PASSWORD", env["KEY_PASSWORD"])):
        escaped = value.replace("\\", "\\\\")
        edit("gradle.properties", rf"(?m)^{key}=.*$", f"{key}={escaped}", 1)

    services = json.loads(env["GOOGLE_SERVICES_JSON"])
    names = [c["client_info"]["android_client_info"]["package_name"] for c in services.get("client", [])]
    if package not in names:
        fail("google-services.json has no Android app with the package name in APP_PACKAGE")
    for target in ("TMessagesProj_App/google-services.json", "TMessagesProj/google-services.json"):
        if (ROOT / target).exists():
            (ROOT / target).write_text(json.dumps(services), encoding="utf-8")

    # Android's account type must be unique per installed app, or the official app and this one collide.
    contacts = "TMessagesProj/src/main/java/org/telegram/messenger/ContactsController.java"
    edit(contacts, r'"org\.telegram\.messenger"', f'"{package}"')
    for xml in ("auth.xml", "sync_contacts.xml"):
        edit(f"TMessagesProj/src/main/res/xml/{xml}", rf'android:accountType="{re.escape(OFFICIAL)}"',
             f'android:accountType="{package}"', 1)
    edit("TMessagesProj/src/main/res/xml/auth_menu.xml", rf'android:targetPackage="{re.escape(OFFICIAL)}"',
         f'android:targetPackage="{package}"', 1)

    fit_small_runner()
    print("prepare_build: done")


if __name__ == "__main__":
    main()
