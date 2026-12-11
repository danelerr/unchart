# Decisiones técnicas de Unchart

Cada decisión con la documentación o librería que la respalda. Regla del proyecto: primero lo oficial o lo
estándar; código propio solo si no hay nada, y lo mínimo.

| Decisión | Por qué | Respaldo |
|---|---|---|
| Proyecto creado con `npx solana-mobile create … --template kotlin-compose-minimal` | Plantilla oficial que pide la hackathon; trae Seeker Connect y Mobile Wallet Adapter | https://docs.solanamobile.com |
| Firma con Seeker Connect (`signMessages`) sobre un mensaje fijo | Ed25519 es determinista: la misma billetera firmando el mismo texto da siempre la misma firma, así que el mundo se puede regenerar sin guardarlo en un servidor | https://docs.solanamobile.com/android-native/using_mobile_wallet_adapter · RFC 8032 (Ed25519) |
| Semilla = SHA-256 de la firma con `MessageDigest` | Implementación estándar de Java/Android; 32 bytes alcanzan para todos los parámetros del mundo sin generador aleatorio propio | https://developer.android.com/reference/java/security/MessageDigest |
| Mundo dibujado con AGSL `RuntimeShader` | Lo dibuja la GPU; es el camino que usa Google en sus fondos animados del Pixel | https://developer.android.com/develop/ui/views/graphics/agsl/using-agsl |
| Ruido de valor con el hash "Hash without Sine" | Hash estándar en shaders (MIT); AGSL no trae funciones de ruido | https://www.shadertoy.com/view/4djSRW |
| Domain warping para los bordes de acuarela | Técnica pública y estándar para bordes orgánicos | https://iquilezles.org/articles/warp/ |
| Paletas curadas a mano (8 familias) | Lo aleatorio puro da combinaciones feas; la semilla elige familia y terreno | — |
| `minSdk 33` | AGSL `RuntimeShader` existe desde Android 13; Daniel decidió no soportar versiones viejas | https://developer.android.com/reference/android/graphics/RuntimeShader |
| `compileSdk` 37.2 | Backdrop 2.0.2 y Compose 1.13 lo exigen en sus metadatos | Mensaje de `checkDebugAarMetadata` |
| Cristal con Backdrop 2.0.2 (Kyant0, Apache-2.0) | Refracción real (lente) y desenfoque sobre el mundo; orden de efectos según la doc: color, blur, lente | https://kyant.gitbook.io/backdrop |
| Fondo vivo con `WallpaperService` + `lockHardwareCanvas()` | API oficial de fondos animados; el canvas por hardware permite usar `RuntimeShader` | https://developer.android.com/reference/android/service/wallpaper/WallpaperService.Engine |
| Dibujar solo con el fondo visible, transición de 2,6 s al desbloquear y luego quieto | Plan de batería investigado; así lo hace el fondo de clima del Pixel | `D:\moneymax\grants\long-tail-coingecko\ANDROID-WALLPAPER-BATERIA.md` |
| Fondo a resolución completa (por ahora) | Probado: `SurfaceHolder.setFixedSize` lanza `UnsupportedOperationException` en fondos de pantalla. Como solo anima 2,6 s y luego queda quieto, alcanza. Si hace falta bajar costo: `HardwareBufferRenderer` (API 34), como el WeatherEffects de AOSP | https://developer.android.com/reference/android/graphics/HardwareBufferRenderer |
| Quieto en Battery Saver o con el teléfono caliente | `PowerManager.isPowerSaveMode` y `currentThermalStatus` | https://developer.android.com/reference/android/os/PowerManager |
| Colores para Material You con `onComputeColors` | El sistema toma la paleta del mundo; solo se notifica cuando cambia el clima | https://developer.android.com/reference/android/app/WallpaperColors |
| Botón "Set as wallpaper" con `ACTION_CHANGE_LIVE_WALLPAPER` | Abre la vista previa oficial del sistema, donde el usuario confirma | https://developer.android.com/reference/android/app/WallpaperManager#ACTION_CHANGE_LIVE_WALLPAPER |
| La llave de CoinGecko nunca va en el APK | Un proxy en Cloudflare Workers la guarda como secreto y cachea las respuestas | https://developers.cloudflare.com/workers/configuration/secrets/ · https://docs.coingecko.com |
| Programa propio en Solana (`26TfAEXk…NWwZ`, Rust nativo, `solana-program` 2.2) | Regla de Daniel: en hackathons de una cadena, programa propio. Prueba en la cadena que la semilla del mundo salió de la firma del dueño y guarda cada momento congelado | https://explorer.solana.com/address/26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ?cluster=devnet |
| Verificación con el programa nativo Ed25519 y el sysvar de instrucciones | El runtime verifica la firma; el programa lee esa instrucción, exige que la llave sea el dueño y el mensaje el de Unchart, con todos los offsets dentro de la misma instrucción | https://docs.anza.xyz/runtime/programs#ed25519-program |
| Compilado con platform-tools v1.58 (SBPF v3) y desplegado/actualizado con scripts propios | La última CLI de Solana para Windows (1.18) no lee SBPF v3, que devnet exige; los scripts hacen lo mismo que `solana program deploy` con el loader actualizable | `scripts/upgrade-program.ts` |
| Pagador separado del firmante en el programa, y patrocinio desde el Worker | Nadie necesita SOL para congelar un momento. El Worker solo firma transacciones con exactamente la prueba Ed25519 y un `freeze` donde él paga; rechaza cualquier otra instrucción | `worker/src/freeze.ts` · `results/program-tests-2026-12-11.md` |
| Firma de Ed25519 en el Worker con WebCrypto | Sin librerías: Workers trae Ed25519 nativo | https://developers.cloudflare.com/workers/runtime-apis/web-crypto/ |
| Transacciones en la app con `web3-solana` 0.3.1 (Solana Mobile) | Librería oficial: instrucciones, PDAs, mensaje y serialización | https://github.com/solana-mobile/web3-core |
| La semilla sale de la firma de 64 bytes, no del payload firmado | Probado: `signMessages` de Mobile Wallet Adapter devuelve mensaje + firma (184 bytes). La app separa la firma; acepta también billeteras que devuelven solo la firma | `WorldDnaTest.walletPayloadAndBareSignatureGiveTheSameWorld` |
| Identidad Seeker con `@solana-mobile/skr-domain` y `@solana-mobile/skr-genesis-token` | Librerías oficiales de Solana Mobile. El nombre `.skr` principal firma la obra; los dueños del Genesis Token tienen el sol con borde dorado. Se leen en el Worker con un RPC de mainnet propio, porque el público rechaza a Cloudflare | https://github.com/solana-mobile/skr-js |
| Billetera verificada con Digital Asset Links | La identidad de Seeker Connect apunta al sitio de Unchart, que sirve `/.well-known/assetlinks.json` con la huella del certificado del APK. La Fake Wallet pasó de "Verification failed" a "Verification successful" | https://developer.android.com/training/app-links/verify-android-applinks |
| Sitio estático en Workers (landing, assetlinks, ícono, APK) | Assets estáticos de Workers, sin servidor propio | https://developers.cloudflare.com/workers/static-assets/ |
| Widgets con Jetpack Glance (Ventana y Sello) | Librería oficial de widgets; `requestPinAppWidget` para fijarlos desde la app | https://developer.android.com/develop/ui/compose/glance |
| El mundo del widget se renderiza con `Picture` en un bitmap por hardware y se copia a uno normal | Glance no corre shaders; `RuntimeShader` necesita hardware, y RemoteViews necesita un bitmap común | https://developer.android.com/reference/android/graphics/Bitmap#createBitmap(android.graphics.Picture,%20int,%20int,%20android.graphics.Bitmap.Config) |
| Mercado cada 30 min con WorkManager | Los widgets no muestran un día viejo aunque el fondo no se vea; con restricción de red | https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work |
