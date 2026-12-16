# 주소로 APK 만들기

웹사이트 주소와 앱 이름을 넣으면 안드로이드 APK 파일을 만들어 줍니다.
만든 APK는 폰에 복사해서 설치하면 됩니다.

## 방법 1. 컴퓨터에서 직접 만들기

### 한 번만 준비하기
1. JDK 17 설치
2. Android SDK 설치 (Android Studio를 설치하면 함께 들어옵니다)
   - SDK Manager에서 Android 14 (API 34) 플랫폼과 Build-Tools 34.0.0 설치
3. Gradle 8.x 설치 후 `gradle` 명령이 되도록 PATH에 추가
4. 환경변수 `ANDROID_HOME`에 SDK 폴더 지정 (예: `C:\Users\나\AppData\Local\Android\Sdk`)
5. Python 3.10 이상 설치

### 사용하기
- `만들기.bat`을 더블클릭하고 주소와 앱 이름을 입력하면 `결과` 폴더에 APK가 만들어집니다.
- 또는 명령줄에서:

```
python make_apk.py --url https://example.com --name "우리반 게시판"
```

## 방법 2. GitHub에서 만들기 (설치 없이)

1. 이 폴더 내용을 GitHub 저장소에 올립니다.
2. 저장소의 Actions 탭 → "주소로 APK 만들기" → Run workflow
3. 주소와 앱 이름을 입력하고 실행합니다.
4. 실행이 끝나면 실행 화면 아래 "다운로드 링크"에서 APK를 받습니다.

## 주의
- 웹뷰 방식이라 웹사이트를 그대로 보여 줍니다. 카메라나 파일 저장 같은 기능은 제한될 수 있습니다.
- 직접 운영하는 주소(학급 웹앱, 가게 안내 페이지 등)에 사용하시기를 권장합니다.
- 폰에서 설치할 때 "알 수 없는 앱 설치 허용"을 켜야 합니다.

## EXE (Windows 컴퓨터용) 만들기

APK와 함께 Windows 실행 파일(.exe)도 만들 수 있습니다.

- GitHub 자동 빌드(Actions)는 APK와 EXE를 둘 다 만들어 같은 릴리스에 올립니다.
- 컴퓨터에서 직접 만들 때는 `make_exe.py`를 사용합니다. 필요한 것: .NET 8 SDK, `pip install pillow`

```
python make_exe.py --url https://example.com --name "우리반 게시판"
```

EXE는 Windows 10/11에서 실행됩니다. Microsoft Edge WebView2 런타임이 필요한데, 대부분의 Windows에는 이미 설치되어 있습니다.
EXE 파일은 약 70MB입니다. .NET이 함께 들어 있어서 따로 설치할 필요가 없습니다.
