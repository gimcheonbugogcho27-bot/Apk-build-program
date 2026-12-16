@echo off
chcp 65001 > nul
echo ==========================================
echo   주소로 APK 만들기
echo ==========================================
set /p URL=웹사이트 주소를 입력하세요 (https://...):
set /p NAME=앱 이름을 입력하세요 (예: 우리반 게시판):
python "%~dp0make_apk.py" --url "%URL%" --name "%NAME%" --out "%~dp0결과"
echo.
pause
