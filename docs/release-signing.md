# Release signing

Release and preview APKs are signed with the repository release key. The key must never change: Android refuses an
update signed by a different key, so a new key would force every user to uninstall.

- Package: `io.github.madebycli.futon.mihonfix`
- Certificate SHA-256: `12fe17245decb84c98985ddcc08884b874d10a78e4fb747a6ed3e2a42d77b625`

## GitHub Actions secrets

| Secret | Content |
|---|---|
| `KEYSTORE_FILE` | Base64 encoded JKS keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing alias |
| `KEY_PASSWORD` | Private key password |

`release.yml` fails when a secret is missing. `scripts/verify-release-apks.sh` checks the package id, the version and
the certificate of every APK before it is published.

## Creating a key

Only needed if the key is lost. `scripts/create-release-signing-key.sh` creates a keystore without printing the
passwords, refuses to overwrite an existing one and can upload the four secrets with `gh secret set`:

```sh
./scripts/create-release-signing-key.sh --keystore "$HOME/.local/share/clio/release.jks"
./scripts/create-release-signing-key.sh --repo madebycli/Clio --upload
```

Never commit the keystore. Keep an encrypted offline backup.
