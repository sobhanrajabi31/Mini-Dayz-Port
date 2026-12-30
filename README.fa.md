<div align="center">

<img src="android/assets/images/main_menu_logo-sheet0.png" alt="لوگوی Mini DAYZ" width="280" />

# Mini DAYZ — پورت بومی اندروید

**پورت بومی Java + LibGDX (OpenGL ES) بازی Mini DAYZ (نسخه 1.4.1) برای اندروید 7 تا 16.**

[![Latest Release](https://img.shields.io/badge/release-v1.2.12-3DDC84?style=flat-square&logo=github)](https://github.com/sobhanrajabi31/Mini-Dayz-Port/releases/tag/v1.2.12)
[![Android](https://img.shields.io/badge/Android-7–16%20(API%2021–36)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/sobhanrajabi31/Mini-Dayz-Port/releases)
[![Engine](https://img.shields.io/badge/Engine-Java%20%2B%20LibGDX%201.14.0-E76F00?style=flat-square)](https://libgdx.com/)
[![Offline](https://img.shields.io/badge/Offline-100%25%20%7C%20No%20Ads-1E88E5?style=flat-square)](#مرور-کلی)

[English](README.md) · **فارسی**

</div>

---

<div dir="rtl">

## مرور کلی

نسخه اصلی اندروید **Mini DAYZ (v1.4.1)** بر پایه HTML5/Construct 2 داخل Cordova/WebView اجرا می‌شد که در نسخه‌های جدید اندروید دچار مشکل، افت سرعت و ناسازگاری می‌شود. این پورت لایه WebView را با موتور بومی **Java + LibGDX (OpenGL ES)** جایگزین می‌کند و داده‌های اصلی بازی (`data.js`، ایونت‌شیت‌ها، اسپرایت‌ها، تایل‌مپ‌ها، صدا و زبان‌ها) را مستقیم بارگذاری می‌کند.

## ویژگی‌های کلیدی

- **سازگار با اندروید 7 تا 16:** پشتیبانی کامل از تمام‌صفحه/ناچ، ژست برگشت جدید، چندپنجره‌ای و معماری 16KB.
- **گرافیک روان OpenGL ES:** اطلس‌های پویای اسپرایت و متن، مقیاس‌پذیری پیکسلی دقیق، نورپردازی واقعی شب، ذرات و افکت‌های تصویری (سیاه‌وسفید شدن هنگام کم‌خونی، فلاش ضربه، اوت‌لاین).
- **صدای سه‌بعدی کامل:** بازگردانی تمام افکت‌های صوتی با پن استریو، محو شدن بر اساس فاصله و مدیریت صحیح صدا هنگام تماس/اعلان.
- **۱۰۰٪ آفلاین و بدون تبلیغ:** حذف کامل تله‌متری، تبلیغات، ورود حساب کاربری و لینک‌های خارجی.
- **ذخیره/بارگذاری و آنلاک‌ها:** ذخیره فشرده GZIP (نگه‌داری تایمر اکشن‌های در حال انجام در v4)، پشتیبانی از 8 زبان و باز بودن پیش‌فرض تمام 15 کاراکتر و 5 سلاح قابل آنلاک.

## نصب روی اندروید

1. آخرین فایل APK را از صفحه [GitHub Releases](https://github.com/sobhanrajabi31/Mini-Dayz-Port/releases) دانلود کنید.
2. در صورت درخواست اندروید، اجازه نصب از منابع ناشناس را فعال کنید.
3. فایل را نصب و بازی را با نام **Mini DayZ** اجرا کنید.

---

## مشخصات فنی

<div dir="ltr">

| بخش | جزئیات |
| :--- | :--- |
| **موتور و رندر** | VM بومی جاوا (`Engine`, `EventModel`, `Lib`) + رندرر LibGDX `1.14.0` OpenGL ES، اطلس `ShelfAtlas`، نورپردازی شب با FBO (`Destination-Out`)، `SpriteFont2`، `Particles`، گرید فضایی `160px` |
| **پشتیبانی اندروید** | `minSdk 21` / `compileSdk 36` / `targetSdk 36`، تراز 16KB، Edge-to-Edge + Cutout، Predictive Back، `AudioFocus` |
| **صدا و ذخیره** | `AndroidAudio` (`SoundPool` + `MediaPlayer`، پن و افت فاصله)، Save/Load باینری GZIP (`v4` سازگار با `v1` تا `v3`)، 8 زبان |
| **سیاست آفلاین** | صفر تله‌متری، تبلیغ، OAuth یا لینک خارجی (`data.js` پاک‌سازی شده + گارد `OfflinePolicy`) |

</div>

## بیلد محلی

نیازمندی‌ها: **JDK 17** · **Android SDK 36** · **Gradle 8.11.1** · **Python 3**

<div dir="ltr">

```bash
git clone https://github.com/sobhanrajabi31/Mini-Dayz-Port.git
cd Mini-Dayz-Port
gradle :android:assembleRelease --no-daemon
python scripts/render_release_notes.py --changelog CHANGELOG.md --check-all
```

</div>

خروجی APK: `android/build/outputs/apk/release/android-release.apk`

## نقشه راه

- [x] **1.0.x تا 1.2.12:** موتور بومی، فیزیک و LOS، صدای سه‌بعدی، نورپردازی شب، ذرات و ماشین‌ها، سازگاری اندروید 7–16، اطلس‌های گرافیکی، شیدرها و رفع باگ‌های هسته.
- [ ] **1.2.13** *(در حال انجام)*: Save/Load `v4` (حفظ تایمرهای `Wait`)، اصلاح حمله زامبی به چادر و مستندسازی دو‌مخاطبی.
- [ ] **2.0.0+** *(برنامه‌ریزی‌شده)*: ویژگی‌های جدید و نسخه ویندوز (موس و کیبورد).

## محدودیت‌ها

- **Special Game Modes** تا تکمیل کامل حالت Survival موقتاً غیرفعال است.
- این یک پورت غیررسمی و کاملاً آفلاین است؛ تمام قابلیت‌های آنلاین و حساب Bohemia حذف شده‌اند.

## حقوق و مالکیت

- **Mini DAYZ** اثر و متعلق به **Bohemia Interactive** است. تمام دارایی‌ها و داده‌های اصلی متعلق به صاحب حق نشر هستند.
- این پورت غیرتجاری و غیررسمی برای حفظ بازی و سازگاری با اندروید 7 تا 16 ساخته شده است.

</div>
