# Build the keyboard from a clean clone

Use [the research setup](RESEARCH.md) if you need model training, public replay fixtures or an emulator. A keyboard build needs only the Git-tracked app files, JDK 17, Android platform 35, build-tools 35.0.0 and the pinned Android ONNX Runtime. Keep the SDK and build cache outside the checkout.

From the clone in Windows PowerShell, choose a local cache and set the path to your existing Android SDK. The script below uses the prediction runtime recorded in `assets.lock.json`. It checks the AAR hash before calling the existing build.

~~~powershell
$env:KEYBOARD_CACHE = '<absolute path to an isolated build cache>'
$androidSdk = '<absolute path to your existing Android SDK>'
$phase2 = Join-Path $env:KEYBOARD_CACHE 'phase2'
New-Item -ItemType Directory -Force $phase2 | Out-Null
if (!(Test-Path "$phase2/sdk")) {
    New-Item -ItemType Junction -Path "$phase2/sdk" -Target $androidSdk | Out-Null
}
$runtime = Get-Content assets.lock.json -Raw | ConvertFrom-Json |
    Where-Object path -eq 'phase2/ort.aar'
$aar = Join-Path $phase2 'ort.aar'
if (!(Test-Path $aar)) { Invoke-WebRequest $runtime.url -OutFile $aar }
if ((Get-FileHash $aar -Algorithm SHA256).Hash -ine $runtime.sha256) {
    throw 'Android runtime checksum mismatch'
}
& ./app/BUILD.ps1
# BUILD verifies the current APK signature.
~~~

The build writes the APK beside the checkout and creates a local development signing key inside the cache when needed. The build fetches pinned speech assets on first use. Current builds request optional microphone access for offline dictation. The historical 0.4.2 verifier checks signature validity, production package identity, zero uses-permissions, the non-debuggable manifest, exact assets from the checkout and inference libraries for arm64 and x86_64. A newly generated key is suitable for a separate test environment. Use the existing signing identity to update an installed build and preserve stored learning. Never commit or share the signing key or its password. Use [the installation guide](../app/INSTALL.md) to enable Satz on Android.

For code changes, include a short description of the behavior and any tests run. Use the [emulator suite](../app/everyday/REPRODUCE.md) with public or synthetic inputs. Keep reports free of editor contents, personal vocabulary, clipboard contents and keystroke traces. Changes to model assets should include hashes, source and license notices, and a paired evaluation.

A fresh authenticated clone of the first sync checkpoint `3742345` built successfully from the installed Android SDK and hash-checked ORT AAR in a new cache with a disposable signing key. APK signature verification passed and its manifest declared no uses-permissions. This check shared the installed SDK, so it is evidence of clone completeness and build setup.
