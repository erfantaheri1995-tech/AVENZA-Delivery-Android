# اتصال خروجی AVENZA ERP

فایل `AVENZA_ERP_4.3.6.py` و HTML اصلی در این مخزن موجود نیست؛ بنابراین این مخزن ERP را تغییر نمی‌دهد و ادعایی درباره تغییر آن ندارد. برنامه مستقل است و فایل صادراتی واقعی ERP را بارگذاری می‌کند.

## قرارداد فایل ورودی

خروجی باید HTML تحویل فعلی AVENZA باشد و منطق و داده واقعی سفارش را حفظ کند. صفحه باید متغیرهای `ITEMS` و `META`، تابع‌های `processScan(raw, method)`, `findCode(raw)`, `renderItems()`, `updateStats()`, `receiptObject()`, `exportReceipt()` و `saveLocal()` و ساختار اصلی فارسی/RTL را داشته باشد. هر عضو `ITEMS` باید `id`, `qr`, `title`, `size`, `frame`, `color`, `thick`, `dual`, `seq`, `qty`, `sheet`, `already_delivered` و `previous_scan` را مطابق قرارداد ERP حفظ کند. مقدار `qr` باید متن کامل و چندخطی چاپ‌شده روی برچسب باشد.

می‌توان HTML را مستقیم یا در ZIP قرار داد. نام پیشنهادی `Warehouse_Delivery.html` است؛ در ZIP دارای چند HTML، برنامه انتخاب فایل را نمایش می‌دهد. برنامه HTML را از ZIP استخراج عمومی نمی‌کند.

## اتصال پل اسکن و رسید

پس از بارگذاری صفحه، میزبان تابع `window.AVENZA_ANDROID_SCAN(rawValue)` را فراهم می‌کند که QR کامل را با روش `android-mlkit` به `processScan` اصلی می‌دهد. خروجی `receiptObject()` باید همان قرارداد فعلی را بسازد و فیلدهای `schema: "cutflow.delivery.v2"`, `receipt_id`, `order_fingerprint`, `order`, زمان‌ها، گیرنده، شمارنده‌ها، `items`, `signature_png` و `device_saved` را بدون تغییر نام حفظ کند. برای هر آیتم، `delivered` و `scan` با `at` و `method` نگهداری شود.

در WebView، خروجی `exportReceipt()` به پل محدود Android متصل می‌شود تا JSON از طریق Storage Access Framework ذخیره شود؛ از دسترسی مستقیم فایل یا API عمومی فایل استفاده نکنید. پیشرفت صفحه در localStorage وب‌ویو باقی می‌ماند؛ برای جداسازی سفارش‌ها، همان `STORE_KEY` و fingerprint موجود در HTML اصلی باید حفظ شود.

## محدودیت امنیتی فایل HTML

HTML در مبدأ محلی کنترل‌شده اجرا می‌شود؛ دسترسی `file://`, شبکه، فرم‌های وب و ناوبری خارجی مسدود است. منابع HTML باید درون‌خطی یا داده‌ای باشند. این برنامه به سرور ERP یا همگام‌سازی ابری متصل نیست.
