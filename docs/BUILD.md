# Building from source / 직접 빌드하기

This project is a pure-Java Android app. The included Linux build script is designed for x86_64 Linux and downloads missing Android SDK components and Gradle from their official distribution endpoints. Windows and macOS automatic setup have not been verified.

이 프로젝트는 순수 Java Android 앱입니다. 포함된 자동 빌드 스크립트는 Linux x86_64를 기준으로 제공되며 Windows/macOS 자동 구축은 검증되지 않았습니다.

## Requirements / 요구 사항

- JDK 17 (JRE alone is insufficient)
- Bash, curl, unzip, coreutils
- USB host support on the target Android device (Android 6.0 / API 23 or later)
- Gradle 8.9, AGP 8.7.3, Android SDK Platform 35, build-tools 35.0.1 (the script can obtain missing components)
- Internet access for the first build (SDK, Gradle and Maven dependencies)

The project uses minSdk 23, targetSdk 34 and compileSdk 35. No NDK is required.

## First local build / 최초 자체 빌드

Run these commands from the project root. The first command runs the standalone Java tests. The second builds a release APK and prompts for a password to create a new **local development signing key**. Use a password of at least six characters and keep it private.

프로젝트 최상위 디렉터리에서 실행합니다. 첫 명령은 단위 테스트를 실행하며, 두 번째는 자체 개발용 서명키를 생성하여 APK를 빌드합니다. 새 키를 위한 비밀번호를 입력하세요.

```bash
./test.sh
EO_ALLOW_NEW_KEY=1 ./build.sh
```

The default private key is stored locally under `signing/local-build.p12`. Keep the key and its password securely for subsequent updates. Neither the official release key nor a pre-generated development key is distributed with the source.

자체 서명키는 `signing/local-build.p12`에 저장됩니다. 이후 업데이트를 위해 키와 비밀번호를 안전하게 보관하세요. 공식 배포용 서명키는 공개 소스에 포함되지 않습니다.

## Subsequent builds / 이후 빌드

```bash
./build.sh
```

Enter the same keystore password when prompted. The script deliberately refuses to create a new key unless `EO_ALLOW_NEW_KEY=1` is set, so a missing keystore does not silently change the signing identity.

기존 키의 비밀번호를 입력하세요. 키가 사라지면 자동으로 다른 키를 생성하지 않도록 하였습니다.

The signed APK is created at:

```text
dist/Samsung-USB-C-FM-Radio-v0.5.2.apk
```

The script verifies the APK signature and alignment and prints its SHA-256 hash.

## Using your own existing release key / 기존 개인 서명키 사용

Set `EO_KEYSTORE` to the path of your own PKCS12 keystore and `EO_KEY_ALIAS` to its alias. The default interactive password prompt avoids hard-coding a secret.

기존 개인키를 사용하려면 아래와 같이 직접 지정하세요. 기존 키를 소스 디렉터리 밖에 보관하는 것을 권장합니다.

```bash
EO_KEYSTORE="/path/to/private-key.p12" \
EO_KEY_ALIAS="your-key-alias" \
./build.sh
```

For noninteractive signing, securely supply `EO_KEYSTORE_PASS` through the process environment. Do not commit the value or put it in a script that will be published. The build script refuses to generate a replacement if the explicitly supplied keystore is missing.

A self-built APK signed with a different key cannot update an existing installation signed with the official release key. Export presets/favorites before uninstalling an existing installation if necessary.

서로 다른 키로 서명된 APK는 기존 설치 위에 업데이트할 수 없습니다. 필요한 경우 삭제 전에 프리셋 및 즐겨찾기를 내보내세요.

## SDK and Gradle configuration / SDK 및 Gradle 구성

The default build searches `sdk/` and environment-specified SDK locations. Missing components and Gradle are downloaded with pinned SHA-256 checks. Dependencies are resolved from the repositories configured in the project.

| Variable | Purpose |
|---|---|
| `EO_SDK_ROOT` | Override project-local SDK directory |
| `ANDROID_SDK_ROOT`, `ANDROID_HOME` | Existing Android SDK fallback |
| `ANDROID_BUILD_TOOLS` | Explicit build-tools directory |
| `ANDROID_PLATFORM_JAR` | Explicit API 35 android.jar |
| `EO_GRADLE_HOME` | Existing Gradle 8.9 installation |
| `EO_OUTPUT_DIR` | Override APK output directory |

The script creates a normalized SDK layout under the ignored `.build/` directory. If an existing `local.properties` defines `sdk.dir`, rename or remove it before using the script; it is not modified automatically.

Your SDK, Gradle cache, output APKs and private signing materials are excluded by `.gitignore`. Do not add them to the public repository.

## Install and test / 설치 및 테스트

With Android platform-tools installed and a device connected:

```bash
adb install -r dist/Samsung-USB-C-FM-Radio-v0.5.2.apk
```

The APK requires compatible Samsung USB-C FM earphones and USB host support. Test operation and audio output with the device at a safe volume. Compatibility is not guaranteed for every device.
