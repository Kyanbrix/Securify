# Discord Verification

A small web app that verifies people before they get into a Discord server.

Someone opens the verify page, passes a Cloudflare captcha and logs in with Discord. The app then adds them to the server, gives them the verified role, and lets staff know in a webhook channel. If something about the login looks like an alt account, staff get a heads-up too. Nobody is ever blocked automatically: the final call is always a human's.

It's built with Spring Boot (Java 21) and PostgreSQL.

## How it works

1. The visitor opens `/verify` and solves the Cloudflare Turnstile check.
2. They click "Verify with Discord" and approve the login on Discord.
3. Discord sends them back to `/auth/discord/redirect`. The app:
   - adds them to the server (if they aren't in it yet) and gives them the verified role,
   - posts a "new joiner" message to the staff webhook,
   - runs the alt check (see below),
   - shows them a "you're verified" page.

The server owner and people who are already verified get their own pages instead, and anyone who cancels on Discord gets a friendly "you cancelled" page.

## Alt account flags

Each new verification is saved in the `verification_record` table (people who were already verified, and the owner, skip this). When a new verification looks suspicious, staff get one red "Possible alt account" message listing what matched:

- **Same browser fingerprint**: another account verified from the same browser (using the open-source [FingerprintJS](https://github.com/fingerprintjs/fingerprintjs), which is hosted inside the app).
- **Same network**: another account verified from the same IP address. The IP is never stored as-is, only as a scrambled hash.
- **New account**: the Discord account is less than 7 days old.

The message also shows the device details the browser reported (OS, browser, screen, timezone, language, CPU cores, memory, GPU) for the new account and for each matched account, so staff can compare them.

These are hints, not proof. Two people on identical phones or the same Wi-Fi can match, and someone determined can switch browsers or networks. Check before acting.

## Running it locally

### What you need

- Java 21
- PostgreSQL running on `localhost:5432` (the defaults are user `postgres`, password `password`, database `postgres`; change them in `application.properties`)
- A Discord application with a bot, and the bot invited to your server
- A Cloudflare Turnstile widget

### Discord setup

In the [Discord Developer Portal](https://discord.com/developers/applications):

- Under **OAuth2**, add the redirect `http://localhost:8080/auth/discord/redirect`.
- Invite the bot to your server with **Manage Roles** and **Create Invite** permissions.
- In your server's role list, drag the bot's role **above** the verified role, or it won't be able to hand it out.

### Secrets

Copy `.env.example` to `.env` and fill it in. `.env` is git-ignored, so your secrets stay on your machine:

```bash
cp .env.example .env
```

Filled in, it looks like this:

```properties
TOKEN=your-bot-token
client.id=your-oauth-client-id
client.secret=your-oauth-client-secret
turnstile.site_key=your-turnstile-site-key
turnstile.secret=your-turnstile-secret
webhook.url=https://discord.com/api/webhooks/...
ip.salt=any-long-random-text
```

`ip.salt` is what scrambles IP addresses. Pick something long and random and don't change it later, or old network matches stop working. If you leave it out, the "same network" check is simply turned off.

For local testing you can use Cloudflare's test keys: site key `1x00000000000000000000AA` and secret `1x0000000000000000000000000000000AA`. A real Turnstile widget won't load on `localhost` unless you add it to the widget's hostnames.

### Server settings

The rest lives in `src/main/resources/application.properties`:

| Setting | What it's for |
|---|---|
| `guild.id` | The server people are verifying for |
| `role.verified.id` | The role given after verification |
| `role.already-verified.ids` | Roles that count as "already verified" (comma-separated) |
| `discord.redirect.uri` | Where Discord sends people back to |
| `alt-check.client-ip-header` | Leave empty locally. Set it to `CF-Connecting-IP` only when the app sits behind Cloudflare, otherwise visitors could fake their IP |

The full Discord login link is in `utils/Constant.java`. Its `redirect_uri` has to match `discord.redirect.uri` exactly.

### Start it

```bash
sh ./gradlew bootRun
```

Then open <http://localhost:8080/verify>.

To run the tests (they need the local database running):

```bash
sh ./gradlew test
```

### Or with Docker

```bash
docker build -t discord-verification .

docker run --rm -p 8080:8080 \
  --env-file .env \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://host.docker.internal:5432/postgres \
  --add-host=host.docker.internal:host-gateway \
  discord-verification
```

Your `.env` is never copied into the image; `--env-file` hands the secrets over when the container starts. Inside a container `localhost` means the container itself, so `SPRING_DATASOURCE_URL` points the app at the database on your machine instead. The image doesn't run the tests, so run `sh ./gradlew test` first.

## Project layout

```
src/main/java/com/github/kyanbrix/restapi/
  controllers/   login, Discord callback, page routes
  service/       Turnstile check, alt detection, webhook messages, tokens
  repository/    database access
  utils/         IP hashing, device details, Discord ID helpers
src/main/resources/static/
  login.html and the result pages, shared css/theme.css, js/vendor (FingerprintJS)
docs/superpowers/ design notes and plans for the alt-detection work
```

## Privacy

The login page tells visitors what's stored: their Discord ID and username, a browser identifier, a scrambled network address and basic device details. If you run this for a community with members in the EU or similar places, make sure your server rules or privacy notice cover it too. Nothing is deleted automatically at the moment.
