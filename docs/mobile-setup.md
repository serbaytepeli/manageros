# Mobile setup: running ManagerOS on your iPhone

This guide assumes an Apple Silicon Mac (for example a MacBook Air) and a physical iPhone. No Apple Developer
account or Xcode is needed: the app runs inside **Expo Go**.

## 1. Prerequisites

| On the Mac | Notes |
|---|---|
| Docker Desktop for Mac (Apple Silicon) | Runs PostgreSQL and both backend services |
| Node.js 22 LTS | For example `brew install node@22` |
| Git | To clone the repository |

| On the iPhone | Notes |
|---|---|
| **Expo Go** from the App Store | Must support **SDK 58**, which is what the app uses. Update Expo Go if it shows an SDK mismatch. |
| Same Wi-Fi as the Mac | Guest or "client isolation" networks block phone-to-Mac traffic. Use a normal home or office network, or the Mac's own hotspot. |

## 2. Why `localhost` does not work on the phone

On the iPhone, `localhost` (127.0.0.1) means the iPhone itself, so the API running on your Mac is not there.
The app has to call the Mac by its **LAN IP address**, for example `http://192.168.1.20:8080`.

The app reads the API address from `EXPO_PUBLIC_API_URL` when the bundle is built. `scripts/mobile-start.sh`
finds your Mac's LAN IP (`ipconfig getifaddr en0`) and sets the variable for you.

To find the IP yourself: **System Settings → Wi-Fi → Details… → IP address**, or run:

```bash
ipconfig getifaddr en0
```

## 3. Start the backend

From the repository root:

```bash
scripts/setup-env.sh
```

```bash
scripts/load-demo.sh
```

`setup-env.sh` creates `.env` with random secrets (only once; it never overwrites). `load-demo.sh` builds and
starts the stack with the synthetic demo account and prints the demo password. Use `scripts/start.sh` instead
if you want an empty system and plan to register your own account.

The core API listens on all interfaces (`0.0.0.0:8080`) so the phone can reach it. Check it from the Mac,
replacing the IP with your own:

```bash
curl http://192.168.1.20:8080/actuator/health
```

The expected response is `{"status":"UP"}`.

## 4. Start the app

```bash
scripts/mobile-start.sh
```

The script prints the API URL it uses, warns if that URL is not reachable, installs npm packages on the first
run, and starts Expo in LAN mode. Then:

1. Open the **Camera** app on the iPhone and scan the QR code shown in the terminal.
2. Tap the banner to open it in Expo Go.
3. If iOS asks to allow Expo Go to find devices on your **local network**, tap **Allow**. Without this
   permission the app cannot reach your Mac.
4. Sign in with `demo@manageros.local` and the password printed by `load-demo.sh`, or register a new
   account.

To use a different address (for example a second network interface or a remote server):

```bash
scripts/mobile-start.sh http://192.168.1.50:8080
```

Manual equivalent:

```bash
cd mobile && npm ci && EXPO_PUBLIC_API_URL=http://<mac-ip>:8080 npx expo start --lan
```

## 5. Troubleshooting

| Symptom | Fix |
|---|---|
| "Cannot reach the server" / network error in the app | Check that the iPhone is on the same Wi-Fi. Open `http://<mac-ip>:8080/actuator/health` in Safari on the iPhone. If that fails, see the next rows. |
| Safari on the iPhone cannot open the health URL | macOS firewall: **System Settings → Network → Firewall → Options** and allow Docker (`com.docker.backend`) incoming connections. VPNs on either device can also block LAN traffic. |
| The app still calls an old IP after you changed networks | The URL is fixed when the bundle is built. Stop Expo and run `scripts/mobile-start.sh` again. If needed, also run `npx expo start --clear`. |
| Expo Go says the project needs a newer SDK | Update Expo Go from the App Store. The project uses Expo SDK 58. |
| QR code opens but loading stalls | Network blocks the Metro port (8081 on the Mac). Try `npx expo start --tunnel` from `mobile/` (needs internet). The API URL must still be reachable from the phone. |
| Face ID does not appear | Enable **Settings → App lock** inside ManagerOS. Expo Go asks for Face ID permission the first time. |
| The microphone shows "ses tanıma yapılandırılmamış" | Server speech-to-text is off by default (`MANAGEROS_SPEECH_PROVIDER=none`). Tap the microphone key on the iPhone keyboard and speak Turkish, then tap **Analiz et**. To record in the app instead, configure `openai` (see [voice-capture.md](voice-capture.md)). |
| The microphone was denied | iOS Settings → Expo Go → Microphone. The app asks only when you first record. |
| Notifications do not show | Allow notifications for Expo Go in iOS Settings, then turn on the reminders in **Settings → Notifications**. Lock-screen text is generic on purpose. |

## 6. Development builds (optional)

Expo Go is enough for all features. If you later want an installable development build:

```bash
cd mobile && npx expo run:ios --device
```

This needs Xcode, a free or paid Apple ID signing team, and the iPhone connected by cable. The app identifier
is `com.manageros.app`. iOS blocks plain-HTTP requests in standalone builds (App Transport Security), so serve
the API over HTTPS for such builds, or add a development-only ATS exception. Nothing is published to the App
Store or TestFlight by this project.

## 7. Language

The app uses Turkish by default. It switches to English when the iPhone's language is English, and you can
change it any time in **Settings → Language**.

## 8. Simulator (optional)

With Xcode installed, `cd mobile && npm run ios` opens the iOS Simulator. There, `http://localhost:8080`
works because the simulator shares the Mac's network.
