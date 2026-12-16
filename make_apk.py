#!/usr/bin/env python3
"""주소(URL)를 넣으면 웹뷰 APK를 만들어 주는 도구.

사용 예:
  python make_apk.py --url https://example.com --name "우리반 게시판"
  python make_apk.py --url https://example.com --name "우리반" --out ./결과

필요한 것 (PC에 한 번만 설치):
  - JDK 17 이상
  - Android SDK (command-line tools, platform 34, build-tools 34.0.0)
  - Gradle 8.x (gradle 명령이 PATH에 있어야 함)
  - 환경변수 ANDROID_HOME 에 SDK 경로 지정 (또는 --sdk 옵션)
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import hashlib
from pathlib import Path
from urllib.parse import urlparse

DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

HERE = Path(__file__).resolve().parent
TEMPLATE = HERE / "template"


def validate_url(url: str) -> str:
    url = url.strip()
    parsed = urlparse(url)
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        raise SystemExit(f"[오류] 올바른 주소가 아닙니다: {url}\n  https://로 시작하는 주소를 입력하세요.")
    return url


def make_app_id(url: str) -> str:
    """주소에서 안정적인 패키지 이름을 만든다. 예: com.urlapp.a1b2c3d4"""
    digest = hashlib.sha1(url.encode("utf-8")).hexdigest()[:8]
    return f"com.urlapp.a{digest}"


def xml_escape(text: str) -> str:
    return (text.replace("&", "&amp;").replace("<", "&lt;")
            .replace(">", "&gt;").replace('"', "&quot;"))


def write_icons(work: Path, icon_path: str | None) -> None:
    """앱 아이콘(ic_launcher.png)을 화면 밀도별 크기로 만든다. 아이콘이 없으면 파란 기본 아이콘."""
    from PIL import Image

    if icon_path:
        img = Image.open(icon_path).convert("RGBA")
        w, h = img.size
        side = min(w, h)
        left, top = (w - side) // 2, (h - side) // 2
        img = img.crop((left, top, left + side, top + side))
    else:
        img = Image.new("RGBA", (192, 192), (70, 120, 200, 255))
    for density, px in DENSITIES.items():
        out = work / "app/src/main/res" / f"mipmap-{density}"
        out.mkdir(parents=True, exist_ok=True)
        img.resize((px, px), Image.LANCZOS).save(out / "ic_launcher.png", format="PNG")


def build(url: str, name: str, out_dir: Path, sdk: str | None, icon: str | None = None) -> Path:
    url = validate_url(url)
    app_id = make_app_id(url)
    safe_name = xml_escape(name.strip() or "웹앱")

    work = HERE / "work" / app_id
    if work.exists():
        shutil.rmtree(work)
    shutil.copytree(TEMPLATE, work)

    # 1) 패키지 폴더 만들기 (템플릿의 임시 폴더 이름을 실제 패키지 경로로 바꿈)
    java_root = work / "app/src/main/java"
    placeholder = java_root / "__PKG_PATH__" / "MainActivity.java"
    package_dir = java_root.joinpath(*app_id.split("."))
    package_dir.mkdir(parents=True, exist_ok=True)
    shutil.move(str(placeholder), str(package_dir / "MainActivity.java"))
    shutil.rmtree(java_root / "__PKG_PATH__")

    # 2) 템플릿 치환
    for path in work.rglob("*"):
        if not path.is_file():
            continue
        if path.suffix not in (".gradle", ".xml", ".java", ".properties"):
            continue
        text = path.read_text(encoding="utf-8")
        text = (text.replace("__APP_ID__", app_id)
                    .replace("__APP_NAME__", safe_name)
                    .replace("__URL__", url))
        path.write_text(text, encoding="utf-8")

    # 2-1) 앱 아이콘 만들기
    write_icons(work, icon)

    # 3) SDK 위치 지정
    sdk_dir = sdk or os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not sdk_dir or not Path(sdk_dir).exists():
        raise SystemExit("[오류] Android SDK 위치를 찾을 수 없습니다. --sdk 또는 ANDROID_HOME을 지정하세요.")
    (work / "local.properties").write_text(f"sdk.dir={Path(sdk_dir).as_posix()}\n", encoding="utf-8")

    # 4) 빌드
    gradle = shutil.which("gradle")
    if not gradle:
        raise SystemExit("[오류] gradle 명령을 찾을 수 없습니다. Gradle 설치 후 PATH에 추가하세요.")
    print(f"[진행] APK 빌드 중... ({name} / {url})")
    result = subprocess.run([gradle, "-p", str(work), "assembleDebug", "--no-daemon", "-q"])
    if result.returncode != 0:
        raise SystemExit("[오류] 빌드에 실패했습니다. 위 로그를 확인하세요.")

    apk = work / "app/build/outputs/apk/debug/app-debug.apk"
    if not apk.exists():
        raise SystemExit("[오류] APK 파일이 만들어지지 않았습니다.")

    out_dir.mkdir(parents=True, exist_ok=True)
    safe_file = re.sub(r'[\\/:*?"<>|]+', "_", name.strip() or "웹앱")
    target = out_dir / f"{safe_file}.apk"
    shutil.copy2(apk, target)
    return target


def main() -> None:
    parser = argparse.ArgumentParser(description="주소를 넣으면 APK를 만들어 줍니다.")
    parser.add_argument("--url", required=True, help="웹사이트 주소 (https://...)")
    parser.add_argument("--name", required=True, help="앱 이름 (예: 우리반 게시판)")
    parser.add_argument("--out", default=str(HERE / "결과"), help="APK를 저장할 폴더")
    parser.add_argument("--sdk", default=None, help="Android SDK 폴더 (선택)")
    parser.add_argument("--icon", default=None, help="앱 아이콘 이미지 파일 (선택, 사진)")
    args = parser.parse_args()

    target = build(args.url, args.name, Path(args.out), args.sdk, args.icon)
    print(f"[완료] APK 파일: {target}")


if __name__ == "__main__":
    sys.exit(main())
