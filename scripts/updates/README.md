# R2 update feed

The Android client reads a public HTTPS manifest and downloads APK objects relative to that manifest URL. The R2 bucket itself can remain private if a Cloudflare Worker serves only the intended update objects.

## Manifest

Start from `manifest.example.json` and upload the completed file as `manifest.json` at the feed root. Each app record must contain:

- `packageName`: the exact package already installed on the device.
- `name`: display name.
- `versionCode`: exact version code embedded in the APK, and newer than the installed version.
- `apk`: relative object key beneath the manifest directory; do not use absolute paths or `..`.
- `sha256`: the downloaded APK's 64-character SHA-256 hex digest.

The APK must be signed with the same signing certificate as the installed app. The client compares the downloaded APK's signer with the installed package; it does not trust a certificate fingerprint from the manifest. The client also checks HTTPS after redirects, bounds the manifest to 1 MB and each APK to 200 MB, and rejects packages that are not already installed.

## Publishing

1. Upload the APK object(s) to the `waze-device-updates` R2 bucket.
2. Calculate SHA-256 for each APK and update `manifest.json`.
3. Serve the manifest and APKs from a public HTTPS URL. The `r2.dev` public domain is currently disabled for this bucket; either configure a Worker that reads this bucket or explicitly enable public access if that is what you intend. Do not make the entire bucket public unintentionally.
4. Enter the manifest's HTTPS URL in TestDPC → Quick access settings → Update manifest URL.

No APKs or manifest are currently present in the bucket, so the updater will remain unconfigured until those objects and a serving URL are supplied.
