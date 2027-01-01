# Install counts and play reports

A Cloudflare Worker and a D1 database, both on the free plan. The app sends nothing until its address is set.

What is kept: a random install number, app version, device model, graphics chip, Android version and country
(installs); the game, its picture settings, frame rate, heat and play time, with the same device details but no
install number (reports). No names, accounts, file paths, logs or IP addresses.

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

Anyone who takes the address out of the app can send made-up entries, so read the numbers as a guide.

## Check

    node --test
