# Yiğiş

`fork build` workflow'i faqat qölda işga tuşadi va öz qiymatlaringiz bilan imzolangan APK yiğadi.

## GitHub Secrets (Settings → Secrets and variables → Actions)

Qiymatlarni özingiz kiritasiz. Ularni repoga ham, muhokamaga ham yozmang.

| Nom | Nima |
|---|---|
| `TELEGRAM_API_ID`, `TELEGRAM_API_HASH` | my.telegram.org → API development tools (har kim özinikini oladi) |
| `APP_PACKAGE` | öz paket nomingiz, masalan `uz.ism.chat` (`org.telegram` bilan boşlanmasin) |
| `KEYSTORE_BASE64` | imzo kaliti fayli, base64 körinişida |
| `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` | kalit ma'lumotlari |
| `GOOGLE_SERVICES_JSON` | Firebase'da şu paket nomi bilan oçilgan Android ilovaning fayli (toliq matni) |
| `APK_PASSWORD` | tayyor APK arxivini oçiş paroli |

Imzo kalitini tayyorlaş (JDK bor kompyuterda):

```bash
keytool -genkeypair -keystore release.keystore -alias fork -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 release.keystore
```

Kalit va parollarni xavfsiz joyda saqlang: yöqolsa ilovani yangilab bölmaydi.

Bildirişnomalar işlaşi uçun Firebase xizmat hisobi kaliti my.telegram.org'dagi ilovangiz sozlamalarida
körsatilişi kerak.

## Natija

`app-encrypted` artefakti içida parolli `app.7z`. Faqat 64-bit ARM (`arm64-v8a`).

## Testlar

`bash .github/fork/run_tests.sh` ilovaning Androidga boğliq bolmagan mantiğini JDK bilan tekşiradi.
