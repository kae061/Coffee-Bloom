# Client demonstration — 2026-12-01

Two requested artifacts: Android video first, interactive iPhone/Safari demonstration second.

## Video (delivered)

`artifacts/client-demo/Coffee-Bloom-client-overview.mp4`: 130 seconds, 1080×1920, H.264/yuv420p, fast-start, Russian captions, silent. Actual Android UI captured on isolated emulator `CoffeeBloomDemo_20261201` / `emulator-5580`; no personal-phone data used. ffmpeg decoded the complete final file without errors. Render script and source captures remain beside it.

## Interactive web demonstration (local implementation ready; NOT published)

Source: `client-demo/`; static output: `client-demo/dist/`. Separate Site project:
`appgprj_6b0efd1b44a4819193386578bd77f668`, persisted in `client-demo/.openai/hosting.json`.
Native Android source is unchanged. Site is private, owner-only; audience question was sent to the user and remains unanswered. Do not change audience without explicit answer. Do not create another Site.

Features: 17 native catalog items with local assets; search debounce; categories/favorites; product sizes/milk/syrup; quantity/cart/note; pickup and simulated payment; order edit/status/QR/repeat; local bonus balance/pass/gift; table booking with duplicate protection; OSM directory/map; light/dark/system theme; localStorage and offline service worker. Video is included in the static output.

No real payments, SMS, shop orders, booking or background Android service is performed. Native-only features are identified in the interface. No phone databases or secrets are in the static output.

Checks: JS syntax passes, local HTTP 200. Core assertions pass for 315/630 som modifier totals, 30% points limit, pass eligibility and idempotent rewards. DOM scenario checks pass via `node artifacts/client-demo/check-web.mjs`: order creation/edit/note, favorite/repeat, rewards, gift redemption, duplicate booking and theme. Browser semantic observation displayed menu and drink; browser click/screenshot operation could not be relied on (click returned success with no observed change; screenshot timed out). No claim of physical iPhone/Safari testing.

## Publication blocker

Sites source helper opening result (retain exactly):

```json
{"project_id":"appgprj_6b0efd1b44a4819193386578bd77f668","checkout_path":"C:\\Users\\Pulse\\Documents\\ChatGPT\\кофублум\\client-demo","commit_sha":null}
```

Helper opened source successfully; publishing could not start because new `exec_command(tty:true)` calls fail CreateProcessW against WindowsApps/pwsh.exe with OS error 5. Non-TTY shell works but stdin closes, so cannot safely supply the credential. `node_repl` and CUA runtime both fail writing kernel assets with OS error 3, including after reset. Never put source credentials in files, argv or printed output to work around this.

On restored runtime: obtain a fresh Sites repository credential for the SAME ID, pass through stdin to `site-workflow.mjs` using the opening source result and archivePath outside checkout. Push/package exact source then `sites_save_version_and_deploy_private` for owner-only audience. Poll nonterminal status and verify returned live URL. If user requests public access explicitly, change audience with Sites access tool and use matching deploy operation. No deployment/version exists yet. Expected URL is not proof of publication.
