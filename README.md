# The1Endds Gilla Mod Kit

Simple Android installer for Gilla / VR tools.

## How local APKs work (what you asked for)

Put the APKs you want included **inside** the app here:

```
app/src/main/assets/
├── GillaMod-REVOKE_MENU.apk
├── LightningLauncher.apk
├── DeRootify-v1.0.2.apk
├── Device Unbanner.apk
└── RASPSU.apk          (if you have it)
```

Then rebuild. The app will:
1. Check which packages are already installed
2. Prefer the local file from assets/ (no internet needed)
3. Fall back to download only for tiramisu (the only one with a public URL right now)

## Current built APK
Go to **Actions** → latest successful run → download **Gilla-Mod-Kit-debug** artifact.

## To include the APKs you gave me
1. Clone or download this repo
2. Drop the 4 APKs into `app/src/main/assets/`
3. Commit + push (or just open in Android Studio and build)
4. The next Actions build will bake them into the KIT APK as local assets

Note: GillaMod is ~34MB and Lightning ~2.7MB. That’s fine. RASPSU was never uploaded so it’s not here. tiramisu is 170MB+ so it stays as download only.
