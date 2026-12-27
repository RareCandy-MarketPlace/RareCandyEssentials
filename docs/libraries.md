# Runtime Libraries Architecture

`RareCandyEssentials` keeps zero embedded `jarJar` dependencies (`:jarJar NO-SOURCE`, `0` entries under `META-INF/jarjar/`) and uses an isolated, SHA-256-verified runtime loader (`com.rarecandy.essentials.libs.RuntimeLibraryManager`) targeting `config/rarecandyessentials/libraries/`.

## Managed Libraries

Total download size: `648,026` bytes (`~633 KB`).

| Maven Coordinate | File | Size (Bytes) | SHA-256 |
| --- | --- | --- | --- |
| `net.kyori:examination-api:1.3.0` | `examination-api-1.3.0.jar` | `23446` | `c9237ffecb05428f6eff86216246ac70ce0b47b04c08ea7ca35020fde57f8492` |
| `net.kyori:examination-string:1.3.0` | `examination-string-1.3.0.jar` | `13135` | `7d01fc25a4bb3af0e1662685455f4541fbf4626216ea5846e455c1491e156b8c` |
| `net.kyori:option:1.0.0` | `option-1.0.0.jar` | `13483` | `2bde5a7a2d73fa1166a0f1663a22c3af7d2768ffc4fea331774c3c0f62225d11` |
| `net.kyori:adventure-key:4.17.0` | `adventure-key-4.17.0.jar` | `11158` | `8e5cf570612d6ccedf943ac1716a449de2dd5a90207b7de6f73c0236935b766e` |
| `net.kyori:adventure-api:4.17.0` | `adventure-api-4.17.0.jar` | `396512` | `15c8c2eb1a69d8b1bc914f554353da8ee7cf074c05c8074da9898aee5c70d0d8` |
| `net.kyori:adventure-text-minimessage:4.17.0` | `adventure-text-minimessage-4.17.0.jar` | `160889` | `8372a9e9bc0c0ae21d60e6ce6e284a81c6c96d1ec398f808825015c6f60252f5` |
| `net.kyori:adventure-text-serializer-legacy:4.17.0` | `adventure-text-serializer-legacy-4.17.0.jar` | `29403` | `9d4955542e40eb5b41dbed172b2826acf1cbe3405e002f3360eb2ea578d536ba` |

`MiniMessageRuntimeAdapter` binds these libraries reflectively from an isolated `URLClassLoader` (closed cleanly on `ServerStoppingEvent` to release Windows file locks). If the server is offline and the JARs are absent, `RareCandyEssentials` falls back cleanly to built-in `ColorUtils` formatting with zero startup errors.

## Explicitly Excluded Dependencies

`RuntimeLibraryManager` enforces a hard blocklist preventing duplicate drivers or platform conflicts:

- `HikariCP`, `sqlite-jdbc`, and `mysql-connector-j` (owned by `RareCandyAPI`).
- `Gson`, `Guava`, `NightConfig`, and `SLF4J` (owned by NeoForge).
- `kotlin-stdlib` (prevents collisions with Kotlin for Forge mods).

## Why JDA 5 Is Not Downloaded

`RareCandyEssentials` intentionally keeps its pure JDK 21 Discord Gateway v10 + REST v10 + Webhook + Log4j2 engine rather than loading JDA 5 into `libraries/`:

- JDA 5 pulls `okhttp3` -> `okio-jvm` -> `kotlin-stdlib`, `jackson-*`, `nv-websocket-client`, `commons-collections4`, `trove4j`, and `slf4j-api` (~14 MB of transitive bytecode).
- Under NeoForge `21.1.248` (`TransformingClassLoader` / JPMS module layer), mixing runtime-downloaded `kotlin-stdlib` and `slf4j-api` creates high collision risk with Kotlin for Forge and NeoForge logging.
- The pure JDK 21 engine delivers Gateway v10, REST v10, HTTP `429` `Retry-After` backoff, webhook delivery, replies, attachments, multi-channel text/voice updaters, mute timeouts, ban sync, and Log4j2 console streaming with zero extra JARs and minimal heap overhead.

## Offline / Air-Gapped Setup

1. Set `auto_download_libraries = false` under `[libraries]` in `config/rarecandyessentials/config/core.toml`.
2. Copy the exact 7 JAR filenames listed above into `config/rarecandyessentials/libraries/`.
3. Restart the server. `RuntimeLibraryManager` verifies every SHA-256 hash locally with zero network calls and deletes any tampered or corrupt JAR before refusing to load it.

## Configuration Keys (`config/core.toml`)

- `auto_download_libraries = true`
- `maven_repository = "https://repo1.maven.org/maven2"`
- `download_timeout_seconds = 30` (clamped `5..120`)
