# NayeemAi Agent

একটি Android অ্যাপ যা natural-language (বাংলা/English) নির্দেশকে AI দিয়ে বুঝে,
নির্দিষ্ট কয়েকটি safe action-এ রূপান্তর করে, এবং Android Accessibility Service
দিয়ে সেই action গুলো execute করে (অ্যাপ খোলা, ক্লিক, টাইপ, স্ক্রল ইত্যাদি)।

প্রতিটি ইউজার নিজের AI provider (Gemini / OpenAI / Claude) এবং নিজের API key
অ্যাপের Settings থেকে সেট করে ব্যবহার করে। Key ডিভাইসেই local ভাবে
encrypted থাকে (Android Keystore + EncryptedSharedPreferences) — কোনো central
server-এ যায় না।

---

## ১. Android Studio-তে খোলা

1. এই ZIP extract করুন।
2. Android Studio → **Open** → extract করা `NayeemAiAgent` ফোল্ডার সিলেক্ট করুন।
3. Gradle sync হতে দিন (প্রথমবার internet লাগবে dependencies download করতে)।
   - যদি Gradle wrapper jar না থাকার কারণে sync fail করে, Android Studio
     নিজে থেকেই wrapper জেনারেট করার প্রম্পট দেবে — accept করুন। অথবা
     terminal-এ `gradle wrapper --gradle-version 8.7` চালান।
4. Sync শেষে **Run ▶** চাপুন, বা **Build > Build Bundle(s)/APK(s) > Build APK(s)**
   দিয়ে APK বানান (`app/build/outputs/apk/debug/app-debug.apk`)।

**প্রয়োজনীয় ভার্সন:**
- Android Studio: Koala (2024.1) বা তার পরের version
- JDK 17 (Android Studio-তে বিল্ট-ইন থাকে)
- compileSdk / targetSdk: 34, minSdk: 26 (Android 8.0+)

---

## ২. প্রথমবার ব্যবহারের ধাপ (ইউজারের জন্য)

1. অ্যাপ ইনস্টল করে খুলুন।
2. উপরে ডানদিকে **⚙ Settings** এ যান।
3. একটি AI provider বেছে নিন (Gemini / OpenAI / Claude)।
4. নিজের API key বসিয়ে **Test Connection** চেপে যাচাই করুন, তারপর
   **Save & Use** চাপুন।
5. একই স্ক্রিন থেকে **Accessibility Settings খুলুন** চেপে
   Settings → Accessibility → NayeemAi Agent চালু করুন।
6. মূল স্ক্রিনে ফিরে গিয়ে টেক্সট বা মাইক দিয়ে নির্দেশ দিন, যেমন:
   *"Chrome খুলে YouTube লিখে সার্চ করো।"*

### কোথায় নিজের API key পাবেন
- **Gemini:** https://aistudio.google.com/app/apikey (ফ্রি টিয়ার আছে)
- **OpenAI:** https://platform.openai.com/api-keys
- **Claude:** https://console.anthropic.com/settings/keys

---

## ৩. প্রজেক্ট স্ট্রাকচার

```
app/src/main/java/com/nayeem/aiagent/
 ├─ MainActivity.kt              # Compose NavHost (Command + Settings screen)
 ├─ NayeemApp.kt                 # Application class
 ├─ ai/                          # AI provider abstraction
 │   ├─ AIProvider.kt            # interface every provider implements
 │   ├─ AIProviderType.kt        # GEMINI / OPENAI / CLAUDE enum
 │   ├─ AIProviderFactory.kt     # picks the right implementation
 │   ├─ PromptAndParser.kt       # shared system prompt + strict JSON validator
 │   ├─ GeminiProvider.kt
 │   ├─ OpenAIProvider.kt
 │   └─ ClaudeProvider.kt
 ├─ model/ActionModels.kt        # ActionType enum + AgentAction/AgentPlan data classes
 ├─ data/SecureSettings.kt       # encrypted on-device storage for API keys
 ├─ service/NayeemAccessibilityService.kt   # executes actions on screen
 ├─ executor/ActionExecutor.kt   # runs a plan (list of actions) in order
 ├─ voice/VoiceInputHelper.kt    # wraps Android's built-in SpeechRecognizer
 ├─ util/InstalledAppsHelper.kt  # list installed apps / resolve package names
 └─ ui/
     ├─ AgentViewModel.kt        # screen state + orchestration
     ├─ theme/Theme.kt
     └─ screens/CommandScreen.kt, SettingsScreen.kt
```

### কীভাবে নতুন AI provider যোগ করবেন
1. `AIProviderType` এ নতুন enum value যোগ করুন।
2. `AIProvider` interface implement করে নতুন ক্লাস বানান (existing gemini/openai
   provider দেখে কপি করলেই হবে — `PromptAndParser` reuse করুন)।
3. `AIProviderFactory` তে একটা branch যোগ করুন।
UI/Settings/Executor-এ কিছু পরিবর্তন লাগবে না।

---

## ৪. Signing / Keystore

Debug build (উপরের ধাপ) সরাসরি চালানো/টেস্ট করার জন্য যথেষ্ট, কোনো
keystore লাগে না। Play Store-এ publish করতে চাইলে ভবিষ্যতে নিজের release
keystore বানিয়ে `app/build.gradle.kts`-এ `signingConfigs` যোগ করতে হবে —
সেটা এই ধাপে দরকার নেই।

---

## ৫. নিরাপত্তা ও সীমাবদ্ধতা (গুরুত্বপূর্ণ)

- **AI arbitrary code চালাতে পারে না।** AI শুধু একটা fixed action list
  (`OPEN_APP, CLICK, TYPE, ...`) থেকে বেছে JSON পাঠায়; parser (`PromptAndParser`)
  অজানা/অবৈধ action type বাতিল করে দেয়।
- **Sensitive action-এ confirmation:** AI যদি মনে করে কাজটি sensitive
  (মেসেজ পাঠানো, পেমেন্ট, ডিলিট), সে `requires_confirmation: true` পাঠায় —
  তখন অ্যাপ execute করার আগে ইউজারকে জিজ্ঞেস করে (Settings থেকে বন্ধও করা যায়,
  কিন্তু default ON রাখা হয়েছে)।
- **API key কখনো bundled/hardcoded না।** প্রতিটি ইউজার নিজের key নিজে বসায়,
  local-এ encrypted থাকে, এবং সরাসরি সংশ্লিষ্ট provider-এর official API-তে যায়।
- **Accessibility Service অত্যন্ত powerful permission।** Google Play-তে
  publish করতে গেলে এই ধরনের অ্যাপের জন্য বিশেষ review/policy justification
  লাগে (automation/accessibility apps নিয়ে Play-এর কড়া নীতি আছে) —
  ব্যক্তিগত/sideload ব্যবহারের জন্য কোনো সমস্যা নেই।
- `QUERY_ALL_PACKAGES` পারমিশন ব্যবহার করা হয়েছে যাতে সব ইনস্টলড অ্যাপ
  খুঁজে package name resolve করা যায় — sideload/personal ব্যবহারে সমস্যা নেই,
  তবে Play publish করলে এটাও আলাদা justification চাইতে পারে।

---

## ৬. পরিচিত সীমাবদ্ধতা (v1, ইচ্ছাকৃতভাবে সহজ রাখা হয়েছে)

- কোনো computer-vision/screen-reading নেই — শুধু AccessibilityNodeInfo tree
  থেকে টেক্সট/description মিলিয়ে element খোঁজে। কিছু app (custom-drawn UI,
  Canvas-based UI) এতে element নাও পেতে পারে।
- কোনো autonomous multi-step planning loop নেই — AI একবারে পুরো plan দেয়,
  অ্যাপ সেটা ক্রমান্বয়ে চালায়।
- একটা action ব্যর্থ হলে বাকি plan থেমে যায় (retry/replanning নেই)।

এগুলো ভবিষ্যতে ধাপে ধাপে যোগ করা যাবে প্রয়োজন অনুযায়ী।
