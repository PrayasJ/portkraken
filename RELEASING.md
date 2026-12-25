# Publishing a version of PortKraken

Versions are signed with a private key that only its owner has. **Keep a copy of the key and its password outside GitHub.** Android only updates an app signed with the same key, so losing it means everyone has to uninstall and start again.

## Once

Make the key:

```bash
keytool -genkeypair -v -keystore portkraken.jks -alias portkraken -keyalg RSA -keysize 4096 -validity 10000
```

Then add four secrets in **Settings → Secrets and variables → Actions**:

| Secret | Value |
|---|---|
| `PORTKRAKEN_KEYSTORE_BASE64` | `base64 -w0 portkraken.jks` |
| `PORTKRAKEN_KEYSTORE_PASSWORD` | The key file's password |
| `PORTKRAKEN_KEY_ALIAS` | `portkraken` |
| `PORTKRAKEN_KEY_PASSWORD` | The key's password |

## Each version

1. Write what changed in `docs/release-notes/X.Y.Z.md`, and in `.es`, `.fr`, `.pt` and `.de` if you can. The app shows it once after updating.
2. Run **Actions → Release → Run workflow** with the version, or push a tag:

   ```bash
   git tag v1.0.0 && git push origin v1.0.0
   ```

The workflow tests, builds and signs the app, then publishes `portkraken.apk` and `version.json`. Installed copies read that `version.json` to find the update.

## Website

`site/` is the whole website. It is published at <https://prayasj.github.io/portkraken/> from the `gh-pages` branch: `tools/publish-site.sh` copies it there with the pictures from `docs/screenshots`.

## The extra ports

`tools/extra-ports/list.json` holds the ports the shared catalog doesn't have. Run `tools/extra-ports/refresh.py` to look up their latest versions; it writes `app/src/main/assets/extra-ports.json`. `tools/publish-site.sh` puts that file on the website, where the app looks for a newer copy once a day.
