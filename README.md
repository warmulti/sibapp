# SibVPN Multi-Protocol Android VPN App

اپلیکیشن اختصاصی اندروید (Kotlin + Jetpack Compose + Material 3) متصل به هسته اکانتینگ **SibVPN** با پشتیبانی از ۸ پروتکل:

- **WireGuard** — موتور رسمی `com.wireguard.android:tunnel` (`GoBackend`) آماده استفاده بدون تنظیم اضافه
- **SSTP (TLS 443)** — پیاده‌سازی بومی Pure-Kotlin (`SSTP_DUPLEX_POST` + PPP + PAP/MS-CHAPv2 + IPCP) سازگار با MikroTik / SoftEther / accel-ppp و RADIUS در SibVPN
- **L2TPv2 (UDP 1701)** — پیاده‌سازی بومی Pure-Kotlin Userspace (قابل اجرا روی اندروید ۱۲ تا ۱۵ بدون نیاز به تنظیمات منسوخ سیستم)
- **PPTP (TCP 1723)** — کانال کنترل RFC 2637 + پشتیبانی Root/pppd و تشخیص محدودیت GRE در دستگاه‌های بدون روت
- **VLESS / VMess / XTLS-Reality** — پارسر کامل لینک‌های 3X-UI و سازنده کانفیگ sing-box + اتصال به `libbox.aar`
- **OpenVPN (`.ovpn`)** — پارسر کامل + تزریق خودکار یوزر/پسورد SibVPN + اتصال به `libovpnexec.so`

## بیلد گرفتن APK

```powershell
cd sibvpn-android
.\gradlew.bat assembleDebug
```
فایل خروجی در مسیر زیر ساخته می‌شود:
`sibvpn-android/app/build/outputs/apk/debug/SibVPN-debug.apk`

### فعال‌سازی هسته بومی Xray/sing-box و OpenVPN (اختیاری)
- برای اجرای بومی **VLESS / VMess / Reality**: فایل `libbox.aar` (از ریلیزهای رسمی SagerNet sing-box) را داخل `sibvpn-android/app/libs/libbox.aar` قرار دهید و دوباره `assembleDebug` بگیرید.
- برای اجرای بومی **OpenVPN**: فایل `libovpnexec.so` (از پروژه ics-openvpn) را داخل `sibvpn-android/app/src/main/jniLibs/arm64-v8a/` قرار دهید.

## اتصال به SibVPN Backend

1. بک‌اند SibVPN را اجرا کنید (`cd backend && go run ./cmd/server`).
2. در اپ اندروید آدرس سرور SibVPN (در امولاتور `http://10.0.2.2:8080` و روی گوشی واقعی آدرس سرور شما مثل `http://YOUR_IP:8080`) و یوزر/پسورد اشتراک (مثل `demo_vpn` / `demo1234`) را وارد کنید.
3. تمام سرورهای RAS و لینک‌های 3X-UI کاربر به همراه حجم باقی‌مانده و تاریخ انقضا به‌صورت خودکار در اپ همگام‌سازی می‌شوند.
