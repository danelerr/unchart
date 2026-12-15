# Unchart

**Know the market without opening a chart.**

Unchart personalizes your Seeker with a living watercolor: a live wallpaper and widgets that show how your token
is doing without the stress of a chart. When it rises, color floods back and the sun comes out; when it falls,
the world drains to grey and fog rolls in; its last seven days, from CoinGecko, are the shape of the farthest
mountains. Your wallet's signature paints the world and stamps it with your seal; you pick the token, any token
CoinGecko lists.

For Seeker owners who hold a token and keep opening its chart: Unchart puts it on the wallpaper, so you see how it
is doing every time you unlock the phone.

Built for the **Seeker Mobile Apps** track of Long Tail (CoinGecko × Superteam), December 2026. Everything here was
built during the hackathon (first commit on December 11, 2026), from Solana Mobile's official Kotlin template.

<p>
  <img src="site/public/shots/home.webp" width="155" alt="The live wallpaper with two token stickers, SOL and SKR, and the Why widget: SOL fell 2.7% today, its week in squares">
  <img src="site/public/shots/today.webp" width="155" alt="Today: the token's day is the weather, with CoinGecko data">
  <img src="site/public/shots/why.webp" width="155" alt="Why am I seeing this: the reason in words and the token's week on the mountains">
  <img src="site/public/shots/days.webp" width="155" alt="Days: three days kept on Solana, clear, foggy and sunny">
</p>

**[Watch the demo (2:37)](https://www.youtube.com/watch?v=BxG-ZfsDyXA)** · **[Download the APK](https://github.com/danelerr/unchart/releases/latest)** · Site:
[unchart.camba.tech](https://unchart.camba.tech) · Solana devnet

## For judges

| | Where to see it |
|---|---|
| In 60 seconds | Install the [APK](https://github.com/danelerr/unchart/releases/latest), tap **Look around first**, change the token, tap **?** |
| CoinGecko API | `/coins/markets` (price, 1 h, 24 h and 7 d change, sparkline, icons) and `/search`, through a Worker that keeps the key off the phone. [What each number draws](#how-coingecko-api-is-used); every screen and widget credits the CoinGecko API |
| Solana | Unchart's own program on devnet, [`26TfAE…NWwZ`](https://explorer.solana.com/address/26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ?cluster=devnet): Ed25519 checks of the owner's signatures, fees paid by Unchart's sponsor. [Tests on devnet](#tests-on-devnet), with explorer links |
| Seeker | The wallet's `.skr` name signs the painting, Genesis Token holders get a gold sun, and the [dApp Store listing](#solana-dapp-store) is ready |
| Tested on | Galaxy S23 (Phantom, Solflare), POCO X3 NFC and an Android 16 emulator (Fake Wallet) |
| Demo | [2:37 video](https://www.youtube.com/watch?v=BxG-ZfsDyXA). It was recorded with version 1.3, where keeping a day showed the wallet a transaction; since 1.4 the wallet signs a short text instead |

## Try it

1. Install the APK on a Seeker or any Android 13+ phone with a Solana wallet (Seed Vault, Phantom, Solflare), or on
   an emulator with Solana Mobile's [Fake Wallet](https://github.com/solana-mobile/mobile-wallet-adapter/releases).
   Your wallet stays on its usual network: Unchart only asks it to sign short texts, never a transaction. What
   Unchart keeps on Solana lives on devnet, and Unchart pays for it. No step moves funds, on any network.
2. Tap **Paint mine**, then **Connect & sign**. The wallet shows the exact message you sign (it moves no funds). Your
   signature turns into your seal and paints your world. No wallet at hand? **Look around first** shows sample worlds.
3. On **Today**, tap another token in the row (or **+** to search any token CoinGecko lists): its 24-hour change sets
   the weather, its last 7 days draw the far mountains, and the change sweeps across your world from the sun.
   The round **?** tells you why, in words, and a slider shows the same world on another day, from −4% to +4%.
4. **Set as wallpaper**, then turn the screen off for 30 seconds and back on: the color comes back from the sun.
5. On **You**, tap **Register my world**: one approval registers the world to your wallet with Unchart's program on
   devnet. It's free: Unchart's sponsor pays the fee. The explorer link proves it. Under *On
   your phone*, tap **Token** to make a sticker of any of your tokens, or **Why** to add the week in squares.
6. On **Days**, tap **Keep today**. Tap a kept day and your whole world goes back to its weather, read from Solana.
7. The arrow at the top shares the world as an image, with its story or just the painting, or saves it to the gallery.

---

## How it works

```mermaid
flowchart LR
    W[Your wallet<br/>Seeker Connect / MWA] -- signs a fixed message --> S[Ed25519 signature]
    S -- SHA-256 --> D[World DNA<br/>palette, ridges, water, sun]
    C[CoinGecko API] -- via Cloudflare Worker --> M[Market reading<br/>24 h, 1 h, 7-day sparkline]
    M --> X[Weather and horizon<br/>Foggy, Clear, Sunny, rain<br/>the week as the far ridge]
    D --> R[AGSL shader]
    X --> R
    R --> A[App] & L[Live wallpaper]
    A -- Register my world · Keep today --> P[Unchart program on Solana]
```

1. **Your wallet paints it.** Sign one plain-text message with your Seeker wallet (shown before the wallet opens,
   see [What you sign](#what-you-sign)). Its 64 bytes appear as squares of ink, turn into your **seal**, and the
   seal flies onto the painting while the world is painted underneath. Ed25519 is deterministic, so the same wallet
   always gives the same signature and the same world, on any phone, with nothing stored on a server. SHA-256 of
   the signature picks one of sixteen hand-made palettes and turns it around the color wheel (up to 30°), the
   land (a valley, a coast or dunes), the ridge lines and how sharp they are, the sun, the clouds, the trees or the
   rocks in the sea, how the brush paints (grain, edges, blooms) and the seal: 8×8 squares, mirrored like a
   stamp, pressed in vermilion like a painter's chop. "Your world" shows these traits in plain words.
2. **The market sets the weather.** A drop of 1 % or more in 24 hours brings **Foggy**: the color drains to grey,
   the sun sinks. A flat day is **Clear**. A rise of 1 % or more is **Sunny**: warm, saturated, the sun high and
   orange. The light follows the square root of the move, so small days already show and a 4 % move is the full
   swing. Rain has one rule: it rains on a foggy day, and when the last hour moved 1.5% or more. The farthest ridge is the token's last 7 days from CoinGecko. Today
   says it in words too: "Foggy · SOL fell 3.3% in 24 hours". Follow any token CoinGecko lists: the picker
   starts with six, search finds the rest, the long tail included, and the list is yours to edit and put in order (up to ten; the first five are on the main screen).
3. **The color comes back every time you look.** When you turn the screen on, the painting starts grey on paper
   and the color spreads out from the sun like a wet wash, with pigment gathering on its edge: quick and warm on a
   rising day, slow and cold on a falling one. Then it stays still. Each animation means one thing: a new
   world arrives as squares of data that turn into pigment; another day for the same world (a token, day or night, a
   "what if") sweeps out from the sun, the old painting breaking into small squares only where the change passes; the
   same world seen again gets its color back.
4. **Why am I seeing this?** The reason in words, from CoinGecko's numbers: "Sunny, because MON rose 6.2% in the
   last 24 hours: the sun is high and the colors are vivid. This week it's up 12%, so the far mountains end higher
   than they start." Then numbered marks on the painting itself: the sun (today), the far mountains with a dotted
   line of the token's 7 days, and the seal (your wallet). **What if MON had moved…** is a slider from −4%
   to +4%: let go and your world shows that day, with the price it would mean.
5. **Day and night.** Every palette has both. By default your world follows the phone's dark mode; You can keep
   it always by day or always at night. The market reads the same under the moon: high and bright with northern
   lights on a good day, low behind the fog on a bad one.
6. **Widgets that stand on any wallpaper.** *Token* is a sticker: a token's symbol, its day and its price, in one of six
   shapes and six colors. Your signature picks the first one; add as many as you like, each with its own token, and
   hold one on the home screen to change it. *Why* says the reason in a sentence ("MON rose 6.2% today") and draws the
   token's week in squares, CoinGecko's 56 points, with the last 24 hours in color. When a token falls, the color
   drains. Tap a sticker and the app opens on that token; tap *Why* and it opens the explanation. Both carry
   CoinGecko's attribution.
7. **Register my world.** The first approval registers the world to your wallet with Unchart's own program, which
   proves on chain that the world's seed came from your signature, and keeps today's reading as its first day;
   then "on Solana" shows next to your seal. Every **Keep today** after that adds a dated day. Unchart pays the
   fees. Sign again on another phone and Unchart finds the registration on chain.

Every pixel is computed on the phone from your signature and the market. There are no generated images in the app.

## How Solana Mobile is used

### The Unchart program

[`26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ`](https://explorer.solana.com/address/26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ?cluster=devnet)
on devnet, native Rust (`solana-program` 2.2), source in [`program/`](program/src/lib.rs).

A freeze transaction has three instructions:

1. A call to Solana's native **Ed25519 program**, which verifies the owner's signature over the Unchart message
   (the one that painted the world).
2. A second Ed25519 check: the owner's signature over the day's consent, a line of text such as
   `Day 3: solana +2.10% in 24 h, Sunny.` followed by a code, the first 8 bytes of SHA-256 of the stored reading.
3. The program's `freeze` (version 3, instruction `2`), which reads both checks through the instructions sysvar,
   requires the verified key to be the owner, the first message to be Unchart's and the second to name this exact
   reading and day number, and derives the seed as SHA-256 of the first signature. The first freeze creates the
   owner's **World** account (PDA `["world", owner]`) with that seed; every freeze adds a **Moment** (PDA
   `["moment", owner, index]`) with the coin, price, 24 h change, mood and time.

The wallet signs only text (Mobile Wallet Adapter `signMessages`), never a transaction. Wallets simulate each
transaction they sign on the network they are connected to, so a devnet transaction signed from a wallet on mainnet
looks broken and Phantom blocks it; a signed message has nothing to simulate, and it belongs to no network. The day
number makes each consent good for one moment, once.

The long tail is in the data too: `freeze` version 2 (instruction `1`, what the app sends since December 13) stores
the price as the f64 CoinGecko returned, so a token at $0.000000123456789 keeps every digit, and CoinGecko ids up to
64 bytes; its moments carry the tag `unchmom2`. Version 1 (micro-dollars, ids up to 32 bytes) still works for older
installs, and its moments are untouched.

Anyone can check on chain which wallet a world belongs to.

The payer is a separate signer. Unchart's sponsor pays fees and rent, so nobody needs SOL to freeze a moment. The
app builds the transaction with the sponsor as fee payer and only signer, and our Worker adds the sponsor's
signature only if the transaction holds exactly two Ed25519 checks and one `freeze` where the sponsor is the payer.
Versions 1 and 2, where the owner also signed the transaction, still work for older installs.

### Tests on devnet

[`scripts/test-program.ts`](scripts/test-program.ts) and [`scripts/test-sponsor.ts`](scripts/test-sponsor.ts),
results in [`results/program-tests-2026-12-11.md`](results/program-tests-2026-12-11.md):

| Case | Result |
|---|---|
| First freeze creates the world with seed = SHA-256(signature) | ok · [tx](https://explorer.solana.com/tx/3jDGmoUEw65zVfCoUX1yuZEXc2LKPCwB64gUpJYv5X7SgJ9oy1gTQVhAhiDwvnB5gob9o2Q418LMcGd2jDZsNacD?cluster=devnet) |
| Second freeze adds moment #1 with the same seed | ok · [tx](https://explorer.solana.com/tx/5dcvJMnvNfMaC8Bz49bUzBC8aEyywqcVeMkW59hZPdq57CqovDKohdG3nrJEsVH6KKXHifGhZcLCJDUTZZYD8BQs?cluster=devnet) |
| Freeze without the signature proof | rejected, error 2 |
| Proof signed by another key | rejected, error 3 |
| Proof over another message | rejected, error 3 |
| Skipping to moment #5 | rejected, error 4 |
| Invalid mood value | rejected, error 5 |
| v2 keeps $0.000000123456789 and a 50-byte CoinGecko id | ok · [tx](https://explorer.solana.com/tx/2XUs8nngDXChQwHT2V5uaePXrJYP5gzG8eKHsF4KZDTN53tPUyu6WKENzSS7W5rRocpKqBwnBsMssR2ZpEM3HzEv?cluster=devnet) |
| v2 with a negative price, or an id over 64 bytes | rejected, error 5 |
| Owner with 0 SOL, sponsored by Unchart | ok · [tx](https://explorer.solana.com/tx/4S968i4jM4yTGTDMoka4QeYnNsRNwR3vfTcVhenTKjxHYxqtNGdwE3zmrN551mj2otyUpjJqysL768b4TTJZXkKR?cluster=devnet) |
| Sponsored freeze through the Worker | ok · [tx](https://explorer.solana.com/tx/4Xw8cg8QFwdvG3vM1EyALdRWMGY2uEyob1PQzqSeow3FepKWLQQbn37CM5gKc99MqgdKW6Hmve3u12uLseXpm5S5?cluster=devnet) |
| Sponsored v2 freeze through the Worker (December 13) | ok · [tx](https://explorer.solana.com/tx/51UiuUkJeamnq5xKveCe2hkBiGiMgfdFqA4DBdtk4BZritAzrLxXwz2Z6XdnRKUUi26QpoqnfYKxMi3N9wV2dVZb?cluster=devnet) |
| Worker asked to sign an extra transfer out of the sponsor | refused |
| Freeze from the app (Seeker Connect + Fake Wallet, emulator) | ok · [tx](https://explorer.solana.com/tx/4JWjXjQPeD4cLSV2fNy2jWZ8Cb8oQ7z25hGGTK4UTK6o4EfDJ3YhrpqTHyw4UcoSGZzKe85HHBSaJJLGdwVSioMJ?cluster=devnet) |

Version 3, where the wallet signs text only ([`scripts/test-v3.ts`](scripts/test-v3.ts), December 15, a throwaway
owner through the live Worker):

| Case | Result |
|---|---|
| Day 1 kept with two signed messages, the sponsor as the only signer | ok · [tx](https://explorer.solana.com/tx/BGtiW61TZGaKxRGpxVRHxMuKE3jMBREa3eVNid9PTQzq2FycFiM591PX7Uh8ZtQJya63yNaSR7So4eGtXAknjHd?cluster=devnet) |
| Day 1's consent replayed for day 2 | rejected |
| Consent for another price than the one stored | rejected |
| Another wallet's signature on the right text | rejected |
| Day 2 kept, stored as a version 2 moment with its exact price | ok |
| Register from the app (Seeker Connect + Fake Wallet on mainnet, emulator) | ok · [tx](https://explorer.solana.com/tx/4PP5nJB267aHDp6CRvfXfJPPvD6rtEX14N86S87JEgfH7XWUS2gxh9zCNxeuYogKJZWSmTfqPfGmTyKg8DHyBsBt?cluster=devnet) |
| Versions 1 and 2 after the upgrade (`test-program.ts`) | all 11 cases as before |

### Seeker

- **Your .skr name signs the painting.** The Worker reads the wallet's primary `.skr` name and its Seeker Genesis
  Token from mainnet with Solana Mobile's [`skr-domain`](https://github.com/solana-mobile/skr-js) and
  `skr-genesis-token`. The app, the wallpaper and each frozen moment are signed with the name, like a painter signs
  a canvas.
- **Seeker Genesis holders get a gold sun.** A thin gold-leaf rim around the sun, drawn by the shader, and the
  Genesis number next to the seed.
- **Verified in the wallet.** The app's identity points at [unchart.camba.tech](https://unchart.camba.tech),
  which serves its Digital Asset Links file, so wallets show Unchart as verified.

### Wallet

Created from the official template (`npx solana-mobile create … kotlin-compose-minimal`), signing through
**Seeker Connect** (Mobile Wallet Adapter underneath). Connecting and signing happen inside one `transact` session,
so the wallet opens once. MWA's `sign_messages` returns the message with the signature
appended; the seed is taken from the bare 64-byte signature, which is what the program verifies. A unit test
covers both formats.

### What you sign

Two signatures in Unchart's life, both shown by the wallet before you approve:

| When | What the wallet shows | Standard |
|---|---|---|
| Painting your world | The fixed message below, as plain text | [MWA `sign_messages`](https://solana-mobile.github.io/mobile-wallet-adapter/spec/spec.html) |
| Registering the world or keeping today (the program's `freeze`) | One line of text with the day, the token, its change and the weather, then a code that ties it to the exact reading, such as `Day 3: solana +2.10% in 24 h, Sunny.` Unchart's sponsor sends the transaction and pays for it | [MWA `sign_messages`](https://solana-mobile.github.io/mobile-wallet-adapter/spec/spec.html) |

```text
Unchart

Sign to paint your world.
This signature is the seed of your landscape. It moves no funds and approves nothing.
```

The wallet also shows the app as **verified**, because Unchart's identity URI serves a
[Digital Asset Links](https://developer.android.com/training/app-links/verify-android-applinks) file that matches
the APK's certificate.

Why not [Sign In With Solana](https://github.com/phantom/sign-in-with-solana): a sign-in message carries a nonce
and a time, so it changes every time, and Unchart needs the same message to give the same signature forever (that
is the whole idea: your world can always be painted again). Why not the
[off-chain message format](https://docs.anza.xyz/proposals/off-chain-message-signing): wallets don't all support it
yet, and a plain UTF-8 message is what every MWA wallet already displays as text.

## How CoinGecko API is used

CoinGecko is where the painting's weather and mountains come from. The API key never ships in the app: a Cloudflare
Worker ([`worker/`](worker/src/index.ts)) keeps it as a secret (see [`worker/.env.example`](worker/.env.example))
and serves `/weather?ids=…`, built on
[`/coins/markets`](https://docs.coingecko.com/reference/coins-markets) with
`price_change_percentage=1h,24h,7d` and `sparkline=true`. Answers are cached for one minute, so every phone shares
the same few upstream calls. What the app does with each field:

| CoinGecko field | Where you see it |
|---|---|
| `price_change_percentage_24h_in_currency` | Light, color and sun height; the words "SOL fell 3.3% in 24 hours" |
| `price_change_percentage_1h_in_currency` | Rain, when the last hour moved 1.5% or more |
| `sparkline_in_7d` | The farthest ridge: the Worker averages the week into 56 points (0 to 1) and the shader draws them as mountains |
| `price_change_percentage_7d_in_currency` | "This week it's down 5.7%, so the far mountains end lower than they start", and the token list |
| `image` | The token's symbol in the row of tokens, the token list and the widgets |
| `current_price` | Stored with every frozen moment on chain |

Search uses [`/search`](https://docs.coingecko.com/reference/search-data) through the same Worker (cached for 10
minutes per query), so any token CoinGecko lists can set the weather, the long tail included.

If the Worker can't be reached, the app falls back to CoinGecko's public endpoint, which needs no key (the world
then keeps its own far ridge until the Worker answers again). Every place that shows market data says "Powered by
CoinGecko API" with the reading's time, following CoinGecko's
[attribution guide](https://brand.coingecko.com/resources/attribution-guide).

### Without a connection

The world, the wallpaper and the widgets stay as they were last read, and nothing pretends to be today's:

- the app opens at once with your tokens, their symbols and their last numbers, and you can still switch between them,
  sign your world and go back to the days this phone has seen;
- once a reading is more than 15 minutes old, Today, the token list and "Why am I seeing this?" say you're offline and
  when it was read; the Why widget always carries the date of its data;
- a search that can't be made says so, instead of "nothing found"; Days says it can't reach Solana, instead of "no days
  yet"; a day can't be kept from an old price, and if Solana can't be reached you're told nothing was signed;
- when the connection is back, the market, your days, your Seeker identity and a search left halfway are read by
  themselves, with Android's
  [default network callback](https://developer.android.com/develop/connectivity/network-ops/reading-network-state),
  listened to only while the app is on screen.

## Battery

A live wallpaper can't draw all day. Following
[`WallpaperService.Engine`](https://developer.android.com/reference/android/service/wallpaper/WallpaperService.Engine)
and the way Google's own Pixel wallpapers work:

- the watercolor is painted once into a hardware bitmap
  ([`Bitmap.createBitmap(Picture, …, HARDWARE)`](https://developer.android.com/reference/android/graphics/Bitmap#createBitmap(android.graphics.Picture,%20int,%20int,%20android.graphics.Bitmap.Config)))
  and painted again only when the world, the weather or the week changes;
- the color coming back is a cheap shader over that image, for 1.3 to 2.3 seconds at most 60 frames a second, when
  the screen comes back after at least 30 seconds off (a quick glance back keeps the still image); then the
  wallpaper stops drawing;
- it draws one still frame in Battery Saver, with animations turned off, or when the phone runs hot
  (`PowerManager` thermal status);
- it fetches the market when it becomes visible, at most every 15 minutes (every hour when it stays still), sharing
  one request with the app and the widgets; without a network it asks nothing, and when the market can't be reached
  the wait between tries doubles up to 30 minutes; the 30-minute
  widget worker runs only while a widget is placed and the battery isn't low, and reads every token on the home screen
  in one request; widgets are drawn on a plain canvas, without the GPU, and only the ones placed;
- the wallet's .skr name and Genesis Token are read again after 6 hours, not every time the app opens;
- each world is painted once, off the main thread and in small bands, into an image on the GPU that the app, the
  wallpaper and its preview share (they run in the same process): going home from the app paints nothing, and coming
  back shows the world at once;
- the watercolor's noise is a texture made once, not four hashes at every step of every pixel: a whole world takes 29 ms
  of GPU on a POCO X3 NFC instead of 198 (970 in the first version, at full resolution);
- every animation and the rain are drawn over that image, never by painting the watercolor again, and a piece of glass is
  made again only when what it refracts changes, not while a panel opens or a slider moves on it;
- leaving the app stops its work and frees every painting but the one on the wallpaper.

The yardstick is a POCO X3 NFC from 2020 (Snapdragon 732G, Adreno 618, a 120 Hz screen), a phone well below a Seeker: in
3DMark Wild Life it scores [1,113](https://benchmarks.ul.com/hardware/phone/Xiaomi+Poco+X3+NFC+review) and a Seeker
[3,276](https://benchmarks.ul.com/hardware/phone/Solana+Mobile+Seeker+review) (UL's medians, read on December 14, 2026).
Measured there with `dumpsys gfxinfo framestats` and `atrace`:

| On the POCO X3 NFC | Before | Now |
|---|---|---|
| Painting a whole world, on the GPU | 970 ms | 29 ms |
| Late frames while the token list opens | 30 % | 3 % |
| Slowest frame coming back to the app | 154 ms | 37 to 55 ms |
| Frames drawn at rest, app and wallpaper | 0 | 0 |

Ten minutes on the home screen, screen on, with the wallpaper and three widgets in view, took 10 ms of processor time
(`/proc/<pid>/stat`, Android 16 emulator).

A tap on a token becomes its world in about 1 s, 0.85 of it the animation, drawn at the screen's own 120 Hz with one
longer frame (20 to 50 ms) as the words change. A panel is on screen 115 to 135 ms after the tap (130 to 175 just after
installing, before Android compiles the app). A test keeps the screen still at rest
(`WorldStageTest.aScreenAtRestStaysAtRest`). What each change did is in [DECISIONES.md](DECISIONES.md) (in Spanish).

## Design

Liquid glass over the watercolor, with [Backdrop](https://kyant.gitbook.io/backdrop): refraction, blur, a rim of
light and a soft shadow, on continuous-curvature shapes. The glass answers the finger: buttons swell, lean toward
the drag and carry a light under the touch; sheets rise with a spring; in the token picker a drop of glass slides
between tokens, stretching with its speed, and when you let go the world takes that token's weather and week. Panels
export their own glass, so the buttons inside refract the panel and not the raw painting. The interactive pieces
are adapted from Kyant0's [catalog](https://github.com/Kyant0/AndroidLiquidGlass) (Apache-2.0, license in
[`licenses/`](licenses/AndroidLiquidGlass-LICENSE.txt)).

The painting itself is drawn only when something changes (the weather, the token, day or night) and kept as an
image, so the glass refracts a stored image instead of recomputing the watercolor every frame. Type: Fraunces, Instrument Sans and IBM Plex Mono, bundled (SIL OFL). The icon is the
symbol of the brand: the last point of a chart that became a sun over a watercolor brushstroke.

## Build and run

**App** (Android 13+, Kotlin, Jetpack Compose, JDK 21):

```sh
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # world DNA tests, including Ed25519 determinism
./gradlew assembleRelease        # signed with the release key if keystore.properties exists, else the debug key
```

The app needs no keys: it talks to the deployed Worker. The release key and `keystore.properties` are never in the
repository ([Android's pattern](https://developer.android.com/studio/publish/app-signing#secure-shared-keystore)).

**Worker** (Cloudflare Workers). Secrets go in `worker/.dev.vars` for local runs (copy
[`worker/.env.example`](worker/.env.example)) and as Worker secrets in production:

```sh
cd worker
npx wrangler secret put COINGECKO_KEY
npx wrangler secret put SPONSOR_SECRET   # base64 of the sponsor's 64-byte secret key (devnet)
npx wrangler secret put SOLANA_RPC
npx wrangler deploy
```

**Program** (Solana platform-tools v1.58, SBPF v3):

```sh
cd program
cargo build --release --target sbpfv3-solana-solana   # with platform-tools' cargo on PATH
cd ../scripts && npm install
UNCHART_PAYER_KEYPAIR=… npx tsx upgrade-program.ts    # upgrade in place
UNCHART_PAYER_KEYPAIR=… npx tsx test-program.ts       # end-to-end tests on devnet
```

The last Solana CLI built for Windows (1.18) can't read SBPF v3, which devnet requires, so deploys go through the
upgradeable loader by script.

## Solana dApp Store

Ready to submit through the [Publisher Portal](https://docs.solanamobile.com/dapp-store/submit-new-app):

- a release APK signed with Unchart's own key (the store rejects debug builds), `arm64-v8a` included, version 1.4;
- [`publishing/`](publishing/): the 512 px icon, the 1200×600 banner, eight 1080×1920 screenshots and the listing
  text ([`publishing/listing.md`](publishing/listing.md));
- [privacy policy](https://unchart.camba.tech/privacy) and
  [terms](https://unchart.camba.tech/terms), linked inside the app as the developer agreement asks.

## Repository

| Path | What's there |
|---|---|
| `app/src/main/java/com/unchart/world/` | World DNA from the seed, weather, the AGSL watercolor shader |
| `app/src/main/java/com/unchart/market/` | Market client and the market-to-weather mapping |
| `app/src/main/java/com/unchart/chain/` | Freeze transaction (web3-solana) |
| `app/src/main/java/com/unchart/wallpaper/` | The live wallpaper |
| `app/src/main/java/com/unchart/ui/` | Screens, liquid glass, fonts |
| `program/` | The Unchart program (Rust) |
| `worker/` | CoinGecko proxy and freeze sponsor (Cloudflare Worker) |
| `app/src/main/java/com/unchart/widget/` | Glance widgets and the 30-minute market refresh |
| `site/` | Landing page, Digital Asset Links and icon (Cloudflare static assets) |
| `scripts/` | Program upgrade and devnet tests |
| `publishing/` | Solana dApp Store listing: icon, banner, screenshots, texts |
| `DECISIONES.md` | Every technical decision with the doc that backs it (Spanish) |

## License

[MIT](LICENSE). Third-party pieces keep their own licenses, in [`licenses/`](licenses/).

## Credits

Solana Mobile's Seeker Connect, Mobile Wallet Adapter and web3-solana · CoinGecko API · Backdrop, its shapes and its catalog components by Kyant0 ·
value noise hash "Hash without Sine" by Dave Hoskins · domain warping after Inigo Quilez · fonts from Google Fonts.
