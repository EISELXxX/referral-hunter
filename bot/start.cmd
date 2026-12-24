@echo off
rem Double-click to start the bot. The first time it also links the bot to your chat.
chcp 65001 >nul
title Referral Hunter
cd /d "%~dp0"
findstr /r "^TELEGRAM_CHAT_ID=[0-9]" .env >nul 2>nul
if errorlevel 1 (
    ".venv\Scripts\python.exe" -m referral_hunter.bot connect || goto end
)
".venv\Scripts\python.exe" -m referral_hunter.bot run
:end
echo.
pause
