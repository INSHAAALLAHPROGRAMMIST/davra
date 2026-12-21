# Davra

**Davra — Telegram API asosidagi norasmiy Android ilovasi.** Telegram kompaniyasi uni işlab çiqmagan va qöllab-quvvatlamaydi. Asos: [Telegram for Android](https://github.com/TelegramMessenger/Telegram-Android) 13.4.4. Litsenziya: [GPL-2.0 yoki keyingi versiya](#litsenziya).

<img src="docs/ekran-chatlar.png" width="240" alt="Davra: çatlar"> <img src="docs/ekran-yaqinlar.png" width="240" alt="Davra: Yaqinlarim"> <img src="docs/ekran-sozlamalar.png" width="240" alt="Davra: sozlamalar"> <img src="docs/ekran-profil.png" width="240" alt="Davra: profil"> <img src="docs/ekran-albom.png" width="240" alt="Davra: oila albomi"> <img src="docs/ekran-zaxira.png" width="240" alt="Davra: zaxira nusxa"> <img src="docs/ekran-yordam.png" width="240" alt="Davra: yordam va versiya">

*Davra is an unofficial Android client built on the Telegram API. It is not made or endorsed by Telegram.*

[Maqsad](#maqsad) · [Farqlari](#farqlari) · [Qoidalar](#qoidalar) · [Yiğiş](#yiğiş) · [Litsenziya](#litsenziya) · [Asl loyiha](#asl-loyiha-telegram-for-android)

## Maqsad

Davra — yaqinlar yiğilgan joy. Mehr-oqibat va silai rahmni asraşga yordam beradigan, ixçam va özbek alifbosiga moslangan ilova.

## Farqlari

- **Yaqinlarim:** pastki menyudagi PIN ortidagi bölim. Özingiz tanlagan insonlarning hozir körsatayotgan yangiliklari (nima va qaçon), şular haqida bildirişnoma, javobsiz xabar, şaxsiy daftar. Faqat sizni kontaktiga saqlagan yoki sizga yozgan inson uçun; öçirilgan yoki yaşirilgan narsalar kuzatilmaydi.
  - **Muhim sanalar:** Telegramda tuğilgan kunini yozmagan yaqin uçun sanani özingiz qöşasiz; u faqat telefonda turadi. Töy kuni kabi yillik sanalar ham böladi; 7, 3, 1 kun oldin va şu kuni eslatma keladi.
  - **Tabrik:** sana kelganda çatni oçiş yoki özingiz yozgan xabarni şu kunning ertalabiga rejalaştiriş. Ommaviy yuboriş yöq.
  - **Haftalik xulosa:** yaqin sanalar, uzoq yozişilmaganlar va javobingizni kutayotganlar.
  - **Bir yil oldin şu kuni** va **Oila albomi:** öz çatlaringiz va tanlagan guruhlaringiz rasmlari, hammasi telefonda.
  - **Zaxira nusxa:** yaqinlar röyxati, qaydlar va sanalar parolli faylga saqlanadi va tiklanadi.
- **Toza kontent:** GIF va stikerlar tavsiyasisiz rejim, begonalardan kelgan stiker va GIF bosilguniça yopiq.
- **APK qalqoni:** çatdagi APK fayl tizim örnatuvçisiga berilişidan oldin yuboruvçi, ilova nomi, paketi, imzosi va xavfli ruxsatlari körsatiladi. Tahlil telefonning özida. Sozlamalar → Qöşimça imkoniyatlar orqali öçiriladi. Faqat Davrada oçilgan fayllarga ta’sir qiladi: fayl saqlanib, boşqa ilovadan oçilsa, qalqon işlamaydi. Bu antivirus emas: fayl ichidagi kodni tekşirmaydi, «xavfli ruxsat topilmadi» degani «xavfsiz» degani emas.
- 7 tagaça akkaunt: bitta qatorda, öz tartibingizda, guruhlaş va PIN bilan yaşiriş.
- **Asboblar** (Sozlamalar → Qöşimça imkoniyatlar): yuborgan fayllaringiz qidiruvi va Telegramning [takeout API](https://core.telegram.org/api/takeout)si orqali öz ma’lumotlaringiz zaxirasi (kontaktlar, tark etilgan kanallar, çat matni). Nusxalaşni taqiqlaydigan çatlar va öz-özidan öçadigan xabarlar kiritilmaydi.
- Ixçam sozlamalar, özbek tili yangi alifboda, öz belgilari.
- Davra özi heç qanday taşqi AI xizmatiga ma’lumot yubormaydi.

> **Holat:** yangi imkoniyatlar (sanalar, albom, zaxira, asboblar) endi yiğilgan, lekin telefonlarda hali keng sinalmagan.

## Yuklab oliş

[Releases](https://github.com/INSHAAALLAHPROGRAMMIST/davra/releases) sahifasidan `Davra-…-arm64-v8a.apk` faylini yuklang (64 bitli telefonlar, Android 6.0+). Hozirça sinov versiyasi.

Ilova haqida: [asqotar.uz/ilova/davra](https://asqotar.uz/ilova/davra/).

## Qoidalar

[Telegram API shartlari](https://core.telegram.org/api/terms)ga rioya qilişga harakat qilingan: öz `api_id`, öz nom va belgi, homiylik xabarlari özgartirilmagan. Yiğuvçi har kim [öz `api_id`](https://core.telegram.org/api/obtaining_api_id) ni olişi şart.

## Yiğiş

Imzolangan APK `fork build` workflow'i bilan qölda yiğiladi. Buning uçun öz `api_id`, imzo kaliti va Firebase fayli kerak. Qadamlar: [.github/fork/README.md](.github/fork/README.md).

## Litsenziya

[LICENSE](LICENSE) faylida GNU GPL 2-versiya matni bor, manba fayllarining sarlavhalarida esa «GPL v. 2 or later» (GPL-2.0 yoki keyingi versiya) deb yozilgan, asl Telegram for Android loyihasidagi kabi. Davradagi özgarişlar şu şartlar ostida oçiq. Ilova tarkibidagi boşqa mualliflarning qismlari (masalan, rnnoise, libevent, pffft) öz litsenziyalariga ega; ularning matni tegişli papkalarda.

---

## Asl loyiha: Telegram for Android

Quyida asl loyihaning tavsifi, özgartirilmagan holda.

[Telegram](https://telegram.org) is a messaging app with a focus on speed and security. It’s superfast, simple and free.
This repo contains the official source code for [Telegram App for Android](https://play.google.com/store/apps/details?id=org.telegram.messenger).

## Creating your Telegram Application

We welcome all developers to use our API and source code to create applications on our platform.
There are several things we require from **all developers** for the moment.

1. [**Obtain your own api_id**](https://core.telegram.org/api/obtaining_api_id) for your application.
2. Please **do not** use the name Telegram for your app — or make sure your users understand that it is unofficial.
3. Kindly **do not** use our standard logo (white paper plane in a blue circle) as your app's logo.
3. Please study our [**security guidelines**](https://core.telegram.org/mtproto/security_guidelines) and take good care of your users' data and privacy.
4. Please remember to publish **your** code too in order to comply with the licences.

### API, Protocol documentation

Telegram API manuals: https://core.telegram.org/api

MTproto protocol manuals: https://core.telegram.org/mtproto

### Compilation Guide

**Note**: In order to support [reproducible builds](https://core.telegram.org/reproducible-builds), this repo contains dummy release.keystore,  google-services.json and filled variables inside BuildVars.java. Before publishing your own APKs please make sure to replace all these files with your own.

You will require Android Studio 2025.1.4, Android NDK 27.2.12479018 and Android SDK 36.

1. Clone the Telegram source code with its submodules:
   ```bash
   git clone --recursive --shallow-submodules https://github.com/DrKLO/Telegram.git Telegram
   ```
   In case you forgot the `--recursive` flag, change to the `Telegram` directory and run:
   ```bash
   git submodule init && git submodule update --init --recursive --depth=1
   ```
2. Copy your release.keystore into TMessagesProj/config
3. Fill out RELEASE_KEY_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_STORE_PASSWORD in gradle.properties to access your  release.keystore
4.  Go to https://console.firebase.google.com/, create two android apps with application IDs org.telegram.messenger and org.telegram.messenger.beta, turn on firebase messaging and download google-services.json, which should be copied to the same folder as TMessagesProj.
5. Open the project in the Studio (note that it should be opened, NOT imported).
6. Fill out values in TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java – there’s a link for each of the variables showing where and which data to obtain.
7. You are ready to compile Telegram.

### Localization

We moved all translations to https://translations.telegram.org/en/android/. Please use it.
