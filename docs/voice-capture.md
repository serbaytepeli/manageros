# Voice-first capture and the dashboard

This guide covers speaking or typing a note on the **Yakala** (Capture) screen, how ManagerOS turns it into
records, how to configure real AI and speech-to-text, what they cost, and how to check the main scenarios on
an iPhone.

## 1. Start

```bash
scripts/setup-env.sh      # creates .env with random secrets (once)
scripts/start.sh          # Postgres + core + AI service
scripts/load-demo.sh      # optional: fictional demo team (Ahmet Yılmaz, Mehmet Kaya, Ayşe Demir, ...)
scripts/mobile-start.sh   # Expo; scan the QR code with the iPhone camera (Expo Go)
```

The default setup sends no data anywhere. Notes are analysed by the local rule engine (`deterministic`), and
every result is labelled as simulated.

## 2. Using it

- **Microphone:** tap the large microphone on **Yakala**, or the small microphone at the top right of any
  main tab. The app asks for microphone permission only the first time you record.
  - While recording, the button turns red and shows a timer (up to 2 minutes).
  - **Durdur ve kullan** stops and transcribes. **İptal** stops and discards the recording.
  - The transcript appears in the text box, where you can edit it. It is analysed exactly like typed text.
  - The audio file is deleted from the phone as soon as it has been sent, or immediately when you cancel.
    The server never stores audio.
- **Typing:** write the note and tap **Analiz et**.
- **Preview:** each detected record is shown as a compact card, for example:

  ```
  Yeni görev
  Görev:       İthalat işlemlerini tamamla
  Sorumlu:     Ahmet Yılmaz
  Son tarih:   1 Ocak 2027, Cuma
  Hatırlatma:  31 Aralık 2026, Perşembe 09:00 · varsayılan saat
  Öncelik:     Kritik
  [Onayla ve kaydet] [Düzenle]
  ```

  (This example is for a command given on Saturday 26 December 2026.) The card shows only what will be
  saved: no type buttons, no empty fields, no "normal" priority, no date or member pickers. A reminder line
  appears only when you asked for one. When you named the reminder day but not the time, your **default
  reminder time** is used and the card says "varsayılan saat". Change it in **Ayarlar → Bildirimler →
  Varsayılan hatırlatma saati** (09:00 at first).
- **Actions:**
  - **Onayla ve kaydet** saves everything shown with one tap.
  - **Düzenle** opens the full fields: type (Takip / Gözlem / ...), title, description, member, priority,
    due date and reminder time.
  - **İptal** throws the draft away.
- **Questions:** a card asks a short question when something is unclear: which person, which date, which
  existing task, whether it is a follow-up or an observation, or the time of a reminder. Saving stays
  disabled until you answer.
  - **Reminder without a time** ("perşembe bana hatırlat"): pick 09:00, 12:00 or 18:00, type another time, or
    tap **Hatırlatmasız devam et**. The reminder is never dropped without your choice.
  - **Task or observation unclear** ("Ahmet raporlarla ilgilenmeli."): the suggested type is shown; tap
    **Takip** or **Gözlem**.
- **Manual entry:** **Formla takip ekle** opens the normal follow-up form.
- **From a member's page:** **Ekip → (kişi) → Görev ata** opens the same capture screen with that person
  preselected ("Görev: Ahmet Yılmaz"). Say or type only the task, for example "İthalat raporunu cumaya kadar
  hazırlasın, perşembe hatırlat". After saving you return to the member's page. **Formla görev ekle** opens
  the form with the person filled in.
- **Member tasks:** the member's page shows the counts of open, overdue and completed tasks, the open tasks
  with their due dates (critical ones are marked), and the completed tasks behind **Tamamlananları göster**.
  Tap a task to complete, reschedule or edit it.

### What it understands

| You say | Result |
|---|---|
| "Ahmet'e ithalat işlemleriyle ilgili cumaya kadar bitirmesi gereken bir görev verdim." | Follow-up for Ahmet, "İthalat işlemlerini tamamla", due this Friday |
| "Mehmet'e test senaryolarını hazırlaması için pazartesiye kadar süre verdim." | Follow-up for Mehmet, "Test senaryolarını hazırla", due Monday |
| "Ahmet cuma günü ithalat işlemlerini tamamlasın, perşembe sabahı saat dokuzda bana hatırlat." | Follow-up due Friday, with a reminder on Thursday at 09:00 |
| "Ayşe'nin SWIFT analizini yarına kadar tamamlaması gerekiyor. Kritik bir konu." | Critical follow-up for Ayşe, due tomorrow |
| "Mehmet bugün toplantıda çok proaktif davrandı." | Positive observation |
| "Ayşe'nin analiz dokümanlarında daha detaylı çalışması gerekiyor." | Development observation |
| "Ahmet'e ithalat işlemleriyle ilgili bir görev oluştur." | Follow-up "İthalat işlemleri" (no date invented) |
| "Ayşe'nin raporu hazırlaması gerekiyor." / "Ayşe'nin iletişim becerilerini geliştirmesi gerekiyor." | Follow-up / development observation |
| "Ahmet raporlarla ilgilenmeli." | Type question: you choose follow-up or observation |
| "Lisans yenileme onayı tamamlandı." | Completes the matching open follow-up |
| "Ahmet'in ithalat işlemleri görevini pazartesiye ötele." | Moves that follow-up to Monday and keeps its reminder |
| "SWIFT projesini zamanında tamamladık, bunu başarılarımıza ekle." | Achievement |
| "Ödeme servisinde tekrarlayan kesinti yaşanıyor. Bu konuyu haftalık direktör toplantımın kritik konularına ekle." | Agenda item about the outage. Without a previous sentence, a question asks which topic. |
| "Ahmet'e ithalat işlemleriyle ilgili bir görev verdim. Son gün olarak cumayı verdim. Perşembe günü bana hatırlat. Konu çok kritik." | **One** critical task for Ahmet, "İthalat işlemlerini tamamla", due Friday, reminder Thursday at the default time |
| "Ahmet'e ithalat raporunu hazırlama görevi verdim. Son gün cuma." | One task, due Friday |
| "Mehmet pazartesiye kadar test raporunu hazırlasın. Pazar günü bana hatırlat." | One task due Monday, reminder Sunday |
| "Ahmet'e ithalat raporunu, Ayşe'ye SWIFT analizini atadım." | Two independent tasks |
| Several independent sentences | Several cards, saved with one confirmation |

**Dates** are resolved in the manager's time zone (default `Europe/Istanbul`):
- Supported: bugün, yarın, yarına kadar, öbür gün, cuma, cumaya kadar, "cuma'yı son gün olarak verdim",
  "son gün cuma", "cuma günü bitirsin", "pazartesi teslim etsin", gelecek/önümüzdeki çarşamba, haftaya
  (+7 days), üç gün içerisinde, iki hafta sonra, ay sonuna kadar, 15 Ocak'a kadar, 20 Aralık, and "perşembe
  sabahı saat dokuzda". Year and month boundaries roll over (on 26 December, "cuma" is 1 January).
- Deadline and reminder are never mixed up, also in dictation without punctuation.
- A bare weekday means its nearest occurrence, including today. On a Friday, "cuma" means today.
- Vague phrases such as "gelecek hafta" or "yakında" produce a date question instead of a guess.
- A reminder day without an hour uses your default reminder time and the card says so. If that time has
  already passed on that day, you are asked for a time instead.
- A reminder in the past is flagged.

**People** are matched only within your own active team:
- Turkish suffixes are understood: Ahmet'e, Ahmet'in, Ayşe'ye, Mehmet Kaya.
- When two people share a first name, you are asked which one.
- An unknown name produces a question. Employees are never created automatically.
- A first name written without an apostrophe and with a suffix attached ("Aliye") is **not** matched to
  "Ali". Matching it would risk silently assigning the wrong person, so write the apostrophe or use the full
  name.

## 3. Real AI (optional)

The AI never sees real names. Names are replaced with `EMPLOYEE_A`, ... before the call. The AI never returns
database ids. It refers to people and existing tasks only by the aliases and keys it was given. The core
service resolves them, checks ownership and saves the records. Dates and reminder times are always
recalculated by the deterministic date engine, not taken from the model.

1. Put the key in `.env` on the machine that runs the backend. Never put it in the mobile app, and never
   commit it.

   ```
   MANAGEROS_AI_PROVIDER=anthropic          # or openai
   MANAGEROS_ANTHROPIC_API_KEY=<your key>   # or MANAGEROS_OPENAI_API_KEY
   ```

2. Restart the AI service:

   ```bash
   docker compose up -d ai
   ```

3. In the app, open **Ayarlar → Yapay zekâ** and give consent to external processing. Until you do, capture
   returns "consent required". The app shows which provider produced each result.

### Speech-to-text

| `MANAGEROS_SPEECH_PROVIDER` | What happens when you tap the microphone |
|---|---|
| `none` (default) | The status under the button reads "Klavye mikrofonuyla sesli yazmak için dokunun". Tapping it shows, once, "Uygulama içi sesli komut henüz etkinleştirilmedi. Şimdilik klavyenizdeki mikrofonu kullanarak komutunuzu sesli olarak yazabilirsiniz." and focuses the text box. Tap the microphone key on the iPhone keyboard (Dictation, Turkish) and speak. This is real voice input, free, and works in Expo Go. Apple processes the dictation according to the device's Siri & Dictation settings. |
| `openai` | The app records audio and the backend sends it to the configured OpenAI-compatible transcription endpoint (`whisper-1` by default). Needs `MANAGEROS_OPENAI_API_KEY` and consent in the app. |
| `simulated` | Development only. Returns a fixed, labelled transcript. Refused in `prod` unless explicitly allowed. |

To keep audio on your own hardware, run any OpenAI-compatible Whisper server and set
`MANAGEROS_OPENAI_BASE_URL` to it, for example `http://host.docker.internal:8000`.

### Costs

Nothing is mandatory. The default configuration has no subscription and no per-use cost.

- **Claude (`claude-opus-5-5`)**: list price at the time of writing was $4 per million input tokens and $20
  per million output tokens. One capture analysis sends a prompt of about 2–3 thousand tokens and returns a
  few hundred. That is roughly **2–3 US cents per analysis**.
- **OpenAI**: billed per token, and transcription per audio minute.

Always check the provider's current price list. ManagerOS records token usage and an indicative cost per
user (`GET /api/v1/ai-usage`). The per-user daily limit (`MANAGEROS_AI_DAILY_LIMIT`, default 200) caps spend.

## 4. Check the Ahmet / Friday scenario

1. Load the demo data. It includes a fictional "Ahmet Yılmaz".
2. On **Yakala**, type or dictate: *Ahmet'e ithalat işlemleriyle ilgili cumaya kadar bitirmesi gereken bir
   görev verdim.*
3. Tap **Analiz et**. The card shows:
   - Yeni görev
   - Görev: İthalat işlemlerini tamamla
   - Sorumlu: Ahmet Yılmaz
   - Son tarih: the coming Friday (today, if today is Friday)
4. Tap **Onayla ve kaydet**. Open **Bugün**: the counts are refreshed. Open **Takipler**: the new task is
   listed.

The same scenario is covered automatically:
- `VoiceCaptureScenariosTest` in the AI service, with a fixed clock on Wednesday 16 December 2026;
- `SmartCaptureIT` in the core service, which persists to PostgreSQL;
- `CaptureScreen.test.tsx` in the mobile app.

## 5. Check reminders on an iPhone

Reminders are local notifications scheduled on the phone (expo-notifications). They work in Expo Go and need
no push server.

1. Allow notifications when the app asks. You can also enable them in **Ayarlar → Bildirimler**.
2. Capture "*Bugün saat HH:MM'de rapor gönderimini bana hatırlat.*", choosing a time 2–3 minutes from now.
   Confirm.
3. Lock the phone. At that time you get a notification with generic text. Task details are never shown on the
   lock screen.
4. Updates and cancellation:
   - Rescheduling by voice moves the follow-up and its reminder is rescheduled.
   - Completing it ("... tamamlandı") cancels the reminder.
   - Editing or deleting the follow-up also updates the schedule.
   The schedule is rebuilt each time the open follow-up list changes and each time the app returns to the
   foreground.

## 6. Dashboard

- The counter cards use a 2 × 2 grid on phones and four columns when the screen is wide enough. The column
  count is computed from the width and the system text size, so words such as "bekleniyor" never break
  inside the word. At very large accessibility sizes the cards stack in one column.

- The four cards (Bugün, Gecikmiş, Kritik, Yanıt bekleniyor) open **Takipler** filtered to the same view
  that produced the number. The filter row shows the count of the list below it. Tap **Tümü** to clear the
  filter.
- **Takip filters:** Tümü, Açık, Bugün, Gecikmiş, Yaklaşan, Kritik, Bekleyen, Tamamlanan. They wrap onto as
  many rows as the screen width and text size need, so there is no sideways scrolling and no cut-off label.
  Opening **Takip** from the tab bar starts on **Tümü**. Coming back from a task keeps the filter you chose.
- Pull down to refresh: both the dashboard and the briefing are fetched again, and the time of the last
  successful update is shown. If the refresh fails, the previous data stays on screen with a short error
  line. There is no modal.
- In the briefing, critical items come first, then the most overdue. Deadlines are shown in words ("3 gündür
  gecikmiş", "Bugün tamamlanmalı", "Yarın tamamlanmalı"). Tap an item to open it.

## 7. Limitations

- **Expo Go has no native on-device speech recognition module.** Real voice input therefore uses either the
  iPhone keyboard's dictation (default, free) or server-side transcription (`openai`, or a self-hosted
  OpenAI-compatible Whisper). An in-app on-device recogniser would need a development build and a native
  module. This was not added, so that Expo Go keeps working.
- **The local rule engine** (`deterministic`) handles the documented phrasings. Free-form or unusual sentences
  work better with a real AI provider. Either way, nothing is saved without the preview.
- **Completion and rescheduling** match the open follow-up by its title words, and by the person if one was
  named. When two tasks match equally well, you are asked to choose. When none matches, nothing is changed.
- **"Bu konuyu"** refers only to the previous sentence of the same note. There is no long-term conversation
  memory.
- **Reminders** are local to the phone where they were scheduled. Another device schedules its own copy when
  it is opened.
