# Google Play store kit

Everything for the Agent Mesh store listing, in 12 locales. Regenerate the graphics with `./render.sh`. You need Chrome and a network connection for Google Fonts.

| Play Console field | File | Spec |
|---|---|---|
| App icon | `out/icon-512.png` | 512×512, 32-bit PNG, opaque |
| Feature graphic | `out/<locale>/<locale>-feature-graphic.png` | 1024×500 |
| Phone screenshots | `out/<locale>/<locale>-phone-01…08.png` | 1080×1920 (9:16), 8 of 8 slots |
| App name, short and full description, release notes | `listing.csv` | 30 / 80 / 4000 / 500 characters, all checked |
| Launcher icon (in app) | `icon-res/*.xml` | copy to `app/src/main/res/drawable/` |

Locales: `en-US es-419 pt-BR de-DE fr-FR it-IT ja-JP ko-KR zh-CN ru-RU id hi-IN`.
I picked them by Play installs and revenue, plus the ones you asked for. Play isn't available in mainland China, so `zh-CN` mainly reaches Simplified Chinese readers elsewhere, for example Singapore and Malaysia.

## Before you submit

1. **Replace the default robot launcher icon.** The app still ships the Android Studio default. Copy `icon-res/ic_launcher_foreground.xml` and `icon-res/ic_launcher_background.xml` over the files in `app/src/main/res/drawable/`. Also delete the `mipmap-*/ic_launcher*.webp` files, or regenerate them with Image Asset Studio. The store icon and the home-screen icon have to match.
2. **Check the screenshots against the real app.** Frames 2–8 are rebuilt in HTML from the design spec and the real chat screenshot. Play requires screenshots to show the actual app. To use real captures, put `src/captures/<lang>/0N.png` in place (N = 1…8, `<lang>` = a key in `copy.js`, e.g. `de`) and run `./render.sh` again; the frame keeps its headline and uses your capture. Everything inside the phone frames is translated too, from `src/ui.js`, including UI labels, the sample chats and locale-formatted numbers. Once the app's own `strings.xml` translations exist, align `ui.js` with them so the screenshots use the same words as the app. `check-ui.py` runs before every render and fails if a locale is missing a string.
3. **Get the translations reviewed.** Have each language checked by a native speaker if you can, ja, ko, zh and hi first. They are marketing copy, not literal translations.
4. **Import `listing.csv`:** Play Console → Grow users → Store presence → Store listings → Manage translations → Import. The columns are Play locale codes. If the import rejects the layout, export a template from the same screen and paste the cells into it.

## Listing settings

- **Category:** Productivity. **Tags:** AI assistant, Chatbot, Productivity tools, Developer tools.
- **Contact:** website `https://agentmesh.webjected.com`, privacy policy `https://agentmesh.webjected.com/privacy`.
- **Target audience:** 18+. This keeps the Families and AI-content policy surface small for an app that takes API keys and generates open-ended AI output.
- **Content rating (IARC):** answer *yes* to user-generated or AI-generated content and to unrestricted web access (browser tool). Expect a Teen or 12+ rating.
- **Generative AI policy:** Play requires a way to report offensive AI output. The app doesn't have one yet. Before submitting, add a "Report" action to the message bar, for example a mailto link or a link to an issue form.

## Data safety form (suggested answers, your call)

Agent Mesh has no developer server. Play still counts data the app sends off the device to third parties, here the AI providers and MCP servers the user configures.

| Question | Answer |
|---|---|
| Collects or shares data? | Yes: user-initiated sends to the providers the user picks |
| Data types | Messages (prompts and replies), Files and docs (attachments), App activity / other user-generated content |
| Shared? | No. Play treats a user-initiated transfer to a service the user chose as not "shared" |
| Required or optional | Optional: the user chooses provider and content; on-device models send nothing |
| Purpose | App functionality |
| Encrypted in transit | Yes for HTTPS providers. Users can add plain `http://` LAN servers; mention this in the privacy policy |
| Deletion | Users can wipe all data in the app. There is no account, so no server-side deletion is needed |
| Calendar | Read and write on device only; nothing is sent unless the user asks the model to use it |

## Creative direction

- **Icon:** four nodes, three outer and one central agent, wired into a tetrahedron, so the mesh shows up at 48 px. It uses the app's own Glacier blue, so it stands out next to the black, white and purple of most AI apps.
- **Screenshot story,** each frame answering one objection in order: hero, then model choice, offline, MCP tools, approval and safety, browser, scheduled tasks, privacy. Frames 1–3 carry the conversion; Play shows them first on the search results page.
- **Type:** IBM Plex Sans for headlines, JetBrains Mono (the app's font) for eyebrows and tool chips. Noto Sans JP, SC, KR and Devanagari cover the non-Latin scripts, and long headlines shrink to fit.
- **Files:** `src/copy.js` holds every headline, and `src/ui.js` holds the in-app text. Edit them and run `./render.sh` again to A/B test in Store listing experiments.
