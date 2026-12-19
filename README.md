# JARVIS AI (Phase 1 + 2)

Voice chat (Hindi/English/Hinglish) + petrol pump hisaab (sale entry, summary, CSV export for Excel),
app kholna, YouTube search. Sensitive kaam se pehle confirmation, STOP button, API key encrypted.

## APK banane ke 2 tareeke
**A) Sirf phone se (GitHub Actions)**
1. github.com par free account -> New repository (private) -> is zip ke saare files upload karo
   (.github folder samet).
2. Actions tab -> "Build APK" -> Run workflow. 5-8 min baad Artifacts se `jarvis-apk` download karo.
3. Zip kholkar `app-debug.apk` install karo (Unknown sources allow karna hoga).

**B) Android Studio (PC par)**: folder open karo -> Build > Build APK(s).

## Use
Settings mein Anthropic API key (console.anthropic.com) daalo. Mic dabao aur bolo:
"Aaj ki sale enter karo, diesel 500 litre, 45000 rupaye" / "Is hafte ka total batao" / "YouTube par news chalao".

## Abhi nahi hai
Wake word ("Hey Jarvis"), Gmail, .xlsx direct edit, Accessibility app control — agle phases.
