# Muse Multi-Account Manager for Android (Diehao Lite v2.0)

<p align="center">
  <img src="assets/logo.png" width="110" alt="Muse Multi Logo" />
</p>

<p align="center">
  <img src="assets/muse-multi-banner.jpg" width="100%" alt="Muse Multi Showcase" />
</p>

تطبيق أندرويد حقيقي وخفيف وعالي الكفاءة لإدارة حسابات الذكاء الاصطناعي المتعددة (**Meta Muse**، **Hark**، **Cue**، **ChatGPT**، **Claude**، **Gemini** وأي موقع مخصص) بعزل كامل ومستمر بين الجلسات باستخدام **`androidx.webkit:webkit` (`MULTI_PROFILE`)**، مع **نظام فتح النسخة الاحترافية (Pro)** عبر التحقق الحقيقي من معاملات **USDT (TRC20)** على شبكة Tron.

---

## ما الجديد في الإصدار v2.0 (بعد الفحص وإصلاح الأخطاء)
- **مسبح WebView دافئ (Warm WebView Pool):** التبديل بين الحسابات فوري **دون إعادة تحميل الصفحة** ودون فقدان المحادثات النشطة أو موضع التمرير.
- **حقن المنطقة الزمنية قبل تشغيل سكربتات الموقع (`DOCUMENT_START_SCRIPT`):** يضمن تجاوز `Intl.DateTimeFormat` و`getTimezoneOffset` قبل أن يقرأها الموقع (مع Fallback تلقائي للأجهزة الأقدم).
- **مدير كوكيز متعدد الصيغ:** نسخ واستيراد الكوكيز بصيغة `Cookie:` العادية أو `JSON (EditThisCookie)` أو `Netscape cookies.txt`.
- **حد الخطة المجانية + ترقية Pro بـ $3 USDT (TRC20):**
  - الخطة المجانية: حتى **3 حسابات معزولة** (`MAX_FREE_ACCOUNTS = 3`).
  - فتح عدد غير محدود من الحسابات: دفع **$3.00 USDT (شبكة TRC20)** مع **خوارزمية تحقق حقيقية على البلوكشين** عبر **TronGrid API**.
  - التحقق يشمل:
    - صحة صيغة TXID (64 حرف Hex).
    - التحقق من تنفيذ المعاملة بنجاح (`SUCCESS`) وتأكيدها داخل Block.
    - المطابقة الصارمة لعقد USDT الرسمي على Tron: `TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t`.
    - فك تشفير `transfer(address,uint256)` وتحويل Base58Check ↔ Hex (`41...`) مع التحقق من Double SHA-256 checksum.
    - التحقق من المستلم (`PAYMENT_WALLET_ADDRESS`) والمبلغ (`>= 3_000_000` أي `$3.00 USDT`).
    - حماية محلية من إعادة استخدام نفس المعاملة (Replay Protection).
- **شعار لوغو رسمي مدمج** بجميع مقاسات Android (`mdpi` → `xxxhdpi`) وصورة عرض متعددة الحسابات (`assets/muse-multi-banner.jpg`).

---

## ضبط عنوان محفظة الدفع (قبل النشر)
افتح الملف:
```
app/src/main/java/com/agenthub/diehao/billing/BillingConfig.kt
```
وضع عنوان محفظة USDT TRC20 الخاص بك مكان القيمة الافتراضية:
```kotlin
const val PAYMENT_WALLET_ADDRESS = "TYourRealTronTrc20AddressHere..."
```
> **ملاحظة أمنية:** لن يقبل التطبيق أي تفعيل وهمي ما دام العنوان لا يزال على القيمة الافتراضية `YOUR_USDT_TRC20_WALLET_ADDRESS`. للحماية الكاملة ضد التلاعب بالنسخة المُجمّعة على الأجهزة المروّتة، يُنصح مستقبلاً بربط نفس منطق التحقق بخادم مجاني (مثل Cloudflare Worker) لمنع استخدام نفس TXID بين جهازين مختلفين.

---

## بناء ملف APK تلقائياً عبر GitHub Actions (من الهاتف بدون PC)
1. ارفع محتويات المشروع إلى مستودع GitHub (`koreaone10-del/diehao-android-lite`).
2. افتح تبويب **Actions** وسيبدأ **`Build Android APK`** تلقائياً.
3. بعد انتهاء البناء، حمّل **`muse-multi-android-v2-debug-apk`** وثبّته على هاتفك.
