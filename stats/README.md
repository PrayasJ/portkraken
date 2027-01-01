# Install counts and play reports

A Cloudflare Worker and a D1 database, both on the free plan. The app sends nothing until its address is set.

What is kept: a random install number, app version, device model, graphics chip, Android version and country
(installs); the game, its picture settings, frame rate, heat and play time, with the same device details but no
install number (reports). Each report has a code made from the sender's network address and the game with `STATS_KEY`
(a new password starts the counting of senders again). Also: "didn't work" (as a report), problem reports (what the player wrote, and a log only if they added it) and
copies of port ratings and reports. No names, accounts or IP addresses.

## Set up, once

Make a free account at https://dash.cloudflare.com/sign-up, then in this folder:

    npx wrangler login
    npx wrangler d1 create portkraken-stats      # paste the database_id it prints into wrangler.toml
    npx wrangler d1 execute portkraken-stats --remote --file schema.sql
    npx wrangler secret put STATS_KEY            # a long password of your own, to read the numbers
    npx wrangler deploy                          # prints the address

Put the address in the repository's `gradle.properties`:

    portkraken.statsUrl=https://portkraken-stats.YOUR-NAME.workers.dev

Open that address in a browser to see the numbers; give any name and the password.

## Notices

Show one to every app (plain text; a link can't be given):

    npx wrangler d1 execute portkraken-stats --remote --command "INSERT INTO notices (id, title, message) VALUES ('2027-01-a', 'Title', 'Message')"

Take it back with `UPDATE notices SET live = 0`. `min_version`, `max_version` and `level` (`info`, `warning`) narrow it.

## Fixes without a release

See `tools/publish-fixes.sh`. Apps without `portkraken.fixesKey` take none.

A game's numbers and suggested settings are handed out only once three different network addresses agree (`AGREE`
in `worker.js`). That stops one person's mistake or prank, not someone who sends from many addresses.

A database made before the `sender` column was added needs it once, before deploying:

    npx wrangler d1 execute portkraken-stats --remote --command "ALTER TABLE reports ADD COLUMN sender TEXT"

Anyone who takes the address out of the app can send made-up entries, so read the numbers as a guide.

## Check

    node --test
