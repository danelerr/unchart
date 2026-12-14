# Unchart · Solana dApp Store listing

Everything the [Publisher Portal](https://publish.solanamobile.com) asks for, following
[Submit a new app](https://docs.solanamobile.com/dapp-store/submit-new-app) and the
[listing page guidelines](https://docs.solanamobile.com/dapp-store/listing-page-guidelines).

| Field | Value |
|---|---|
| App name (25 max) | Unchart |
| Package | `com.unchart` |
| Version | 1.3 (versionCode 4) |
| APK | `app/build/outputs/apk/release/app-release.apk`, signed with Unchart's release key (`CN=Unchart`, SHA-256 `6D:89:5D:87:52:3D:2B:B9:EB:23:13:32:1B:9C:08:F7:74:7C:1D:3B:20:F8:25:5A:E3:37:C9:9C:8E:E7:11:1B`) |
| Short description (50 max) | The market, without the chart. |
| Category | Lifestyle / Personalization (the closest the portal offers) |
| Icon | [`icon-512.png`](icon-512.png) (512×512, opaque) |
| Banner | [`banner-1200x600.png`](banner-1200x600.png) |
| Screenshots | [`screenshots/`](screenshots/): eight at 1080×1920 (9:16), under 3 MB each |
| Website | https://unchart.parmelia.workers.dev |
| Privacy policy | https://unchart.parmelia.workers.dev/privacy |
| Terms of service | https://unchart.parmelia.workers.dev/terms |
| Support and contact email | Filled in by the publisher in the portal |

## Long description

Your wallet paints your wallpaper, and the market sets its weather.

Sign one line of text with your Seeker wallet. Its signature, 64 bytes only your wallet can make, becomes a
watercolor world no other wallet has: the colors, the land, the mountains, the sun and the brush, stamped with your
wallet's seal. Sign again on any phone and the same world comes back.

Then follow a token, any token CoinGecko lists. Its day is the weather: sunny and warm when it rises, foggy and grey
when it falls, calm when it barely moves. Its last seven days draw the farthest mountains. Every time you turn the
screen on, the color comes back from the sun, quick and warm on a good day, slow and cold on a bad one.

- A live wallpaper for your home and lock screen that draws nothing while you don't look.
- Widgets: token stickers in six shapes and colors, as many as you like, and Why, the reason with your token's week in squares.
- "Why am I seeing this?" tells you, in plain words, what the token did and how it painted your world.
- Put your world on Solana: one approval proves on chain that it came from your wallet. Free; Unchart pays the fee.
- Your .skr name signs the painting, and Seeker Genesis holders get a gold sun.

The market, without the chart. Powered by CoinGecko API.

## What's new in 1.3

First release on the Solana dApp Store.

## Before submitting

1. Publisher account with identity verification approved, and a dedicated publisher wallet with a little SOL (it
   mints the App NFT and each Release NFT).
2. Back up the release keystore and `keystore.properties` (both kept outside git): every update must be signed with
   this same key.
3. Check that the APK installs and connects with a real wallet, and that the site serves the release certificate in
   `/.well-known/assetlinks.json`.
