# খাতা (Khata)

কাস্টমার/সরবরাহকারীর বাকির হিসাব, ক্যাশবক্স, PDF রিপোর্ট, পিন/ফিঙ্গারপ্রিন্ট লক ও এনক্রিপ্টেড ক্লাউড ব্যাকআপ।
Kotlin + Jetpack Compose + Room (SQLCipher) + Firebase।

## GitHub Actions দিয়ে বিল্ড (ধাপে ধাপে)

### ১. Firebase সেটআপ
1. console.firebase.google.com এ প্রজেক্ট খুলুন (Spark/ফ্রি চলবে), Android অ্যাপ যোগ করুন। প্যাকেজ নাম: `com.example.khata`
   (অন্য নাম চাইলে `app/build.gradle.kts` এর `namespace` ও `applicationId` এবং Kotlin ফাইলগুলোর `package`/import একসাথে বদলাতে হবে)।
2. নিচের ধাপ ২-এর সাইনিং কী বানিয়ে তার **SHA-1 ও SHA-256** Firebase-এ অ্যাপের সেটিংসে যোগ করুন।
3. Authentication → Sign-in method → **Google** চালু করুন, সাপোর্ট ইমেইল দিন।
4. *** Google চালু করার **পরে** *** `google-services.json` ডাউনলোড করুন (আগে নামালে `default_web_client_id` থাকবে না)।
5. Firestore Database তৈরি করুন, তারপর `firebase/firestore.rules` এর নিয়ম বসিয়ে Publish করুন।

### ২. সাইনিং কী বানান (একবারই; নিরাপদ জায়গায় ব্যাকআপ রাখুন)
```bash
keytool -genkeypair -v -keystore khata-release.jks -alias khata \
        -keyalg RSA -keysize 2048 -validity 10000
keytool -list -v -keystore khata-release.jks -alias khata      # এখান থেকে SHA-1 / SHA-256 নিন
base64 -w0 khata-release.jks                                    # (macOS: base64 -i khata-release.jks)
```
এই ফাইল হারালে আপডেট ইনস্টল করা যাবে না। `*.jks` কখনো GitHub-এ commit করবেন না (`.gitignore` এ বাদ আছে)।

### ৩. GitHub Secrets
রিপোজিটরি → Settings → Secrets and variables → Actions → New repository secret:

| Secret | মান |
|---|---|
| `GOOGLE_SERVICES_JSON` | `google-services.json` ফাইলের **পুরো লেখা** (কপি-পেস্ট) |
| `KEYSTORE_BASE64` | উপরের `base64` কমান্ডের আউটপুট |
| `KEYSTORE_PASSWORD` | কীস্টোরের পাসওয়ার্ড |
| `KEY_ALIAS` | `khata` |
| `KEY_PASSWORD` | কী পাসওয়ার্ড (কীস্টোরের পাসওয়ার্ডের মতো হলে বাদ দিতে পারেন) |

শুধু `GOOGLE_SERVICES_JSON` দিলেও বিল্ড চলবে, কিন্তু তখন ডিবাগ APK প্রতিবার আলাদা কী-তে সই হয় এবং Google লগইন/ব্যাকআপ কাজ করবে না।

### ৪. বিল্ড চালান
- `main` এ push করলে বা Actions ট্যাব → **Build APK** → *Run workflow* চাপলে বিল্ড হয়।
- শেষে রান-পেজের **Artifacts** থেকে `khata-debug-apk` / `khata-release` (APK + AAB) নামান।
- `git tag v1.0 && git push origin v1.0` দিলে সই করা APK/AAB GitHub **Releases** এও যুক্ত হয়, আর ভার্সন নাম `1.0` হয়।
- `versionCode` = রান নম্বর, তাই প্রতিটি নতুন বিল্ড পুরনোর উপর ইনস্টল হয়।

## লোকালে বিল্ড
`app/google-services.json` বসিয়ে Android Studio-তে খুলুন (Gradle 8.9, JDK 17)। লোকালে KEYSTORE_* ছাড়া চললে ডিফল্ট ডিবাগ কী ব্যবহার হয়।

## নিরাপত্তা নোট
- লোকাল ডাটাবেস SQLCipher দিয়ে এনক্রিপ্টেড; কী Android Keystore-এ। পুরনো `khata.db` থাকলে প্রথমবার চালুর সময় নিজে স্থানান্তর হয় — পুরনো সংস্করণের উপর ইনস্টল করে একবার পরীক্ষা করে নিন।
- ক্লাউড ব্যাকআপ আপনার পাসফ্রেজ দিয়ে AES-256-GCM এ এনক্রিপ্ট হয়; পাসফ্রেজ ভুললে ফেরানো যাবে না।
- নতুন পিন ৬ সংখ্যার (পুরনো ৪ সংখ্যার পিনও চলে)।
- `minify` বন্ধ রাখা আছে; চালু করলে (`isMinifyEnabled = true`) ভালো করে পরীক্ষা করুন।
- `targetSdk = 34`। Play Store-এ দিতে হলে Play-র বর্তমান নিয়ম অনুযায়ী `targetSdk` বাড়াতে হতে পারে।
