# RPGForge — کیت امضا (debug keystore)

فایل: `debug.keystore` (PKCS12، ۲۶۱۸ بایت)

| مورد | مقدار |
|---|---|
| Alias | `androiddebugkey` |
| Store password | `android` |
| Key password | `android` |
| نوع کلید | RSA 2048 |
| Subject / Issuer | `CN=Android Debug, O=Android, C=US` |
| SHA-256 گواهی | `28:6A:42:BE:9A:40:A7:61:4F:AB:D6:D4:A5:3A:09:53:12:F6:B8:17:59:D1:8F:3D:DA:6C:C7:B2:44:47:9D:A1` |
| اعتبار | 2026-11-28 → 2056-11-20 |

با این کلید همهٔ نسخه‌های `v1.0.0` تا `v1.3.0` (هر سه APK) امضا شده‌اند.
برای اینکه آپدیت روی نصب موجود ممکن باشد، همهٔ نسخه‌های بعدی هم باید با همین کلید امضا شوند.

## امضا با apksigner

```bash
apksigner sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --out app-signed.apk app-unsigned.apk
apksigner verify --print-certs app-signed.apk
```

## نکته
این یک کلید **debug** است (نه release). برای انتشار در Play Store باید یک کلید release جدا ساخته و از نسخهٔ بعدی استفاده شود
(تغییر کلید = الزام کاربران به حذف و نصب مجدد).
