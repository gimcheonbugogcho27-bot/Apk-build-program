#!/usr/bin/env python3
"""주소(URL)를 넣으면 Windows 실행 파일(.exe)을 만들어 주는 도구.

사용 예:
  python make_exe.py --url https://example.com --name "우리반 게시판"
  python make_exe.py --url https://example.com --name "우리반" --icon 사진.jpg --out ./결과

필요한 것:
  - .NET 8 SDK (dotnet 명령)
  - Pillow (pip install pillow)
  - Windows 10/11에서 실행 시 Microsoft Edge WebView2 런타임 (보통 이미 설치됨)
"""
import argparse
import hashlib
import re
import shutil
import subprocess
import sys
from pathlib import Path
from urllib.parse import urlparse

HERE = Path(__file__).resolve().parent
TEMPLATE = HERE / "exe-template"


def validate_url(url: str) -> str:
    url = url.strip()
    parsed = urlparse(url)
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        raise SystemExit(f"[오류] 올바른 주소가 아닙니다: {url}\n  https://로 시작하는 주소를 입력하세요.")
    return url


def cs_escape(text: str) -> str:
    """C# 문자열 리터럴 안에 넣을 수 있게 이스케이프한다."""
    return text.replace("\\", "\\\\").replace('"', '\\"')


def write_icon(work: Path, icon_path: str | None) -> None:
    """Windows 아이콘(app.ico)을 만든다. 아이콘이 없으면 파란 기본 아이콘."""
    from PIL import Image

    if icon_path:
        img = Image.open(icon_path).convert("RGBA")
        w, h = img.size
        side = min(w, h)
        left, top = (w - side) // 2, (h - side) // 2
        img = img.crop((left, top, left + side, top + side))
    else:
        img = Image.new("RGBA", (256, 256), (70, 120, 200, 255))
    sizes = [(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)]
    img.save(work / "app.ico", format="ICO", sizes=sizes)


def build(url: str, name: str, out_dir: Path, icon: str | None) -> Path:
    url = validate_url(url)
    app_name = name.strip() or "웹앱"
    digest = hashlib.sha1(url.encode("utf-8")).hexdigest()[:8]

    work = HERE / "work-exe" / digest
    if work.exists():
        shutil.rmtree(work)
    shutil.copytree(TEMPLATE, work)

    # 1) 설정 파일 채우기
    config = work / "AppConfig.cs"
    text = config.read_text(encoding="utf-8")
    text = text.replace("__URL__", cs_escape(url)).replace("__APP_NAME__", cs_escape(app_name))
    config.write_text(text, encoding="utf-8")

    # 2) 아이콘
    write_icon(work, icon)

    # 3) 빌드 (단일 실행 파일, .NET 설치 없이 실행됨)
    dotnet = shutil.which("dotnet")
    if not dotnet:
        raise SystemExit("[오류] dotnet 명령을 찾을 수 없습니다. .NET 8 SDK를 설치하세요.")
    publish_dir = work / "publish"
    print(f"[진행] EXE 빌드 중... ({app_name} / {url})")
    result = subprocess.run([
        dotnet, "publish", str(work / "WebApp.csproj"),
        "-c", "Release", "-r", "win-x64", "--self-contained", "true",
        "-p:PublishSingleFile=true", "-p:EnableCompressionInSingleFile=true", "-p:EnableWindowsTargeting=true",
        "-o", str(publish_dir),
    ])
    if result.returncode != 0:
        raise SystemExit("[오류] EXE 빌드에 실패했습니다. 위 로그를 확인하세요.")

    exe = publish_dir / "WebApp.exe"
    if not exe.exists():
        raise SystemExit("[오류] EXE 파일이 만들어지지 않았습니다.")

    out_dir.mkdir(parents=True, exist_ok=True)
    safe_file = re.sub(r'[\\/:*?"<>|]+', "_", app_name)
    target = out_dir / f"{safe_file}.exe"
    shutil.copy2(exe, target)
    return target


def main() -> None:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description="주소를 넣으면 Windows 실행 파일(.exe)을 만들어 줍니다.")
    parser.add_argument("--url", required=True, help="웹사이트 주소 (https://...)")
    parser.add_argument("--name", required=True, help="앱 이름 (예: 우리반 게시판)")
    parser.add_argument("--out", default=str(HERE / "결과"), help="EXE를 저장할 폴더")
    parser.add_argument("--icon", default=None, help="앱 아이콘 이미지 파일 (선택)")
    args = parser.parse_args()

    target = build(args.url, args.name, Path(args.out), args.icon)
    print(f"[완료] EXE 파일: {target}")


if __name__ == "__main__":
    sys.exit(main())
