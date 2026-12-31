# Signing in to Music Assistant

How a client signs in to each version of the server, and what CasaAmp does with it. Read from the server's source on 2026-12-30: the tags 2.10.16, 2.11.0, 2.11.1 and 2.11.2, and the `dev` branch at `5f57e27b`. What is on `dev` is **not released** and can still change. File names are in `music_assistant/` of `music-assistant/server`.

## What each version offers

| | 2.10.16 (schema 65) | 2.11.0 to 2.11.2 (schema 133) | `dev` (schema 147) |
|---|---|---|---|
| Username and password: `auth/login`, `POST /auth/login` | yes | yes | yes, unless an administrator switched it off (administrators always can) |
| Which methods there are | `auth/providers`, `GET /auth/providers` | the same | also `auth/signin_methods` (schema 145), which adds whether passwords work |
| Home Assistant | redirect; the **token** comes back in the address | the same | redirect; a **one-time code** comes back when the client sends a PKCE challenge (schema 142), else the token |
| Other identity providers (OpenID Connect), passkeys | no | no | the same redirect, `requires_redirect: true` |
| Approval on another device: `auth/device/*` | no | no | yes (schema 147) |
| Accounts without a password | no | only made by a Home Assistant sign-in | yes, also made by an administrator |
| Join codes (`auth/join_code/exchange`) | guests of a party | the same | the same |
| Long-lived tokens (`auth/token/create`) | yes, one year, for integrations | the same | the same |

Sources: `controllers/webserver/auth.py` (all commands), `controllers/webserver/controller.py` (HTTP routes, `/auth/callback`), `controllers/webserver/helpers/auth_providers.py`, `helpers/redirect_validation.py`, `constants.py` (`API_SCHEMA_VERSION`); on `dev` also `controllers/webserver/sign_in_policy.py`, `device_sign_in.py`, `helpers/login_flow.py` and the webserver's `README.md`. The schema steps are server changes #9411 (142), #9461 (145) and #9563 (147).

A session token lasts 30 days from its last use and at most 90 days from when it was made, so every client is asked to sign in again then. A guest's lasts one day.

## Asking before anyone is signed in

These commands work on a connection without a token: `auth/login`, `auth/providers`, `auth/authorization_url`, `auth/join_code/exchange`; from 2.11 `auth/exchange`; on `dev` `auth/signin_methods`, `auth/device/start` and `auth/device/poll`.

`auth/providers` is a list of `{provider_id, provider_type, requires_redirect}`; 2.11 adds `supports_remote_app`, `dev` adds `name` and `icon`. The password form is `builtin`. Home Assistant is `homeassistant`, listed only when the server's Home Assistant provider is set up; released servers give it no name.

`auth/signin_methods` is `{methods: [{provider_id, provider_type, name, icon, requires_redirect, available, unavailable_reason, supports_remote_app}], password_enabled, auto_launch_provider_id, passkey_rp_id}`. The password form is not among the methods.

With passwords switched off, `auth/login` answers `success: false` to anyone who is no administrator. The server allows switching them off only while an administrator has another way in.

## The redirect sign-in

1. `auth/authorization_url {provider_id, return_url, code_challenge?, code_challenge_method?}` answers `{authorization_url, state, expires_at}` (2.10: only the address), or `authorization_url: null` with an `error`. The sign-in is kept 10 minutes. On 2.11 a challenge is refused except over Remote Access, so a client must look at the schema first.
2. The browser opens that address and the user signs in there. The server has its own state (and from 2.11 its own PKCE) with the identity provider.
3. The identity provider returns the browser to the server's `/auth/callback`, on its External URL when the connection that asked came in there, else on its base URL. **The browser must reach that address.**
4. The server sends the browser on to `return_url` with `?code=<token>`, or, for a sign-in with a challenge, `?code=<one-time code>&state=<state>` or `?error=…&error_description=…&state=…`. Before one-time codes nothing comes back when the user cancels: the server shows a page.
5. With a one-time code, `auth/exchange {state, code, code_verifier, device_name}` answers as `auth/login`. A code works once, for 5 minutes, and any try uses it up.

The server decides by the return address. Refused: any scheme but `http`, `https` and `musicassistant://` (the official app's own). Without asking: `localhost`, `127.0.0.1` and `::1`, the server's own addresses, `musicassistant://` and, before `dev`, any private address. Anything else gets a page on which the user confirms the address.

## Approval on another device (`dev` only)

- The device: `auth/device/start {device_name}` answers `{device_code, user_code, verification_url, expires_in: 600, interval: 2}`. `device_code` is its secret; it shows the 8 characters of `user_code` and `verification_url` as a QR code, which opens the web app with the code filled in.
- It then asks `auth/device/poll {device_code}` every `interval` seconds: `status` is `pending`, or once `approved` (with the token and user, as `auth/login`), `denied` or `expired`. An unknown code is `expired`.
- The user who is signed in elsewhere: `auth/device/get {user_code}` tells the device's name, then `auth/device/approve` or `auth/device/deny`. Case, spaces and dashes in the code do not matter. The device becomes **that user**. Guests may not. Wrong codes are slowed down per user.
- It works with passwords switched off, and there is no setting to turn it off. A restart of the server forgets every open sign-in.

## What CasaAmp does

The logic is in `core/session`: `SignInOffer` (what the server offers), `SignInCalls` (the commands above, each on a connection of its own and only to the server that was checked), `BrowserAttempt` and `BrowserSignIn`, `ApprovalSignIn`, `AppReturnLink`. A new version of the server is recognized by its schema number, never by trying.

- The sign-in screen asks the server at the typed address and shows only what it offers. A server that does not answer the question is treated as one with passwords alone.
- **Home Assistant** is built but **switched off** until Home Assistant and Music Assistant have both merged what it needs: neither the sign-in screen nor the page for another device offers it. The switch is `HOME_ASSISTANT_SIGN_IN` in `core/session/SignInOffer.kt`. A server that has nothing else leaves an access token, and the screen says so. Whoever is signed in through it stays so. Switched on, it opens in the system's browser, over the app; never in a view of the app's own, which could read the password. The browser returns to `http://127.0.0.1:<port>/return/<secret>`.
  - Why not the scheme `musicassistant://`: it belongs to another app, any app can claim a scheme, and a released server puts the token itself in the address. Only the app that holds the port gets a loopback request. This is the loopback redirect of RFC 8252.
  - **So the port must never become free while a browser may still come back.** Any app on the device can find it and send it anything, and one that got it closed could bind it and be handed the token. Nothing that is sent there closes it, nothing is counted against anyone, and with every slot taken a newcomer gets the oldest one. It stays bound after the sign-in, after Cancel and after the ten minutes, for as long as the app's process lives, and the next sign-in uses it again. If Android ends that connection all the same, the sign-in ends with an error.
  - **What this cannot cover: the end of the process.** If Android ends CasaAmp, or it is force-stopped, while the browser is still signing in, the port is free, and an app that waits for it could take it. With a one-time code (schema 142) it gets nothing of use, as the verifier is gone with the process. With a released server it gets the token.
  - A return counts only with the 244-bit secret of the sign-in, once, and with the server's `state` where there is one. With a one-time code the verifier never leaves the app.
  - A token that comes after Cancel, too late, or for a screen that is gone is ended at the server at once. One that comes back for an earlier sign-in than the last is not recognized any more, and stays among the user's sessions in Music Assistant until it is removed there or runs out.
  - The page then opens `<application id>://sign-in/<word>`, which brings the app back to the front. Any app can open that link, so it carries nothing but a random word of its own, and does nothing without the right one.
  - Android freezes an app that has been covered for about a minute; a short service holds that off for three minutes, if Android lets it start. After that the browser's last page waits until CasaAmp is opened, which completes the sign-in.
- **What stays in the browser.**
  - Before one-time codes, the server's own last page (`helpers/resources/oauth_callback.html`) stores the token in the browser (`localStorage`, `auth_token`) before it sends the browser on. CasaAmp cannot prevent that. The browser is then signed in to Music Assistant's web app **with CasaAmp's own token**: signing out there signs CasaAmp out, and signing out of CasaAmp signs the browser out.
  - CasaAmp therefore asks for a tab that keeps nothing, which Chrome has from version 136. Where the browser does not say that it can (the category `androidx.browser.customtabs.category.EphemeralBrowsing` of its custom tabs service), an ordinary tab is opened and the screen says that the browser stays signed in.
  - The return address itself holds the token or code. Both of CasaAmp's return pages take it out of the tab at once (`history.replaceState`). They are also answered with status 404, which Chrome 145 did not store in its history when tried on 2026-12-30; that is a habit of the browser and no promise.
- **Approve from another device** is built but **switched off** until a stable release of the server has it: no server offers it, and one that could is treated as a released one. The switch is `APPROVAL_FROM_ANOTHER_DEVICE` in `core/session/SignInOffer.kt`. Switched on, it shows the code, the QR code and the time left, where the server has it, and takes the place of the page below.
- **Sign in from another device**, for servers without approval: a page CasaAmp itself serves on the home network, with a code of 8 characters and ten wrong tries. The QR code opens it with the code in the address. The address alone opens a page that only asks for the code and then goes to that same address, so a wrong code typed there costs the same try; it names no server and hands nothing out. The other device's browser signs in to the server and hands over only the token. It also links to Home Assistant; the browser then returns to that page, on this device's private address.
  - The page has no encryption: the token crosses the home network once in the clear. With one-time codes, Home Assistant brings only a code there that is useless to others.
  - Once a browser was sent to Home Assistant from the page, its port is kept for ten minutes after the page has ended, for the same reason as above. If wrong tries ended the page, that browser still signs in, as its secret is not the code; once the page was closed or renewed, its token is ended. A 2.10 server sets no limit to how late a browser may come back.
  - Several devices may use the page at once: the first one back signs in, and the tokens of the others are ended.
  - What stays in the browser is the same as above, on a device that may be somebody else's, so the page suggests a private tab.
- An address without encryption (`http`) is allowed, as many servers at home have none. The list of servers and the diagnostics report say so; the sign-in screens do not.
- A device without a browser, such as a television, does not show the Home Assistant button. It uses the page above (or approval, once that is switched on).
- However it was got, a token is checked with the server and stored like any other: one account per user and server, in the app's private storage, left out of backups. It is not encrypted beyond what Android does for every app's storage. A token that the server revokes leads back to the sign-in screen, which asks again what the server offers.
